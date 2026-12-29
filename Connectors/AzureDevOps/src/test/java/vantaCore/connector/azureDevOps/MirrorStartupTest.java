package vantaCore.connector.azureDevOps;

import com.sun.net.httpserver.HttpServer;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import vantaCore.connector.azureDevOps.config.InvalidMirrorConfigException;
import vantaCore.connector.azureDevOps.state.MirrorState;
import vantaCore.connector.azureDevOps.state.MirrorState.MirroredTicket;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** The whole application, with both REST APIs faked and a real broker. */
@Testcontainers
class MirrorStartupTest {

    private static final String PROJECT = "11111111-1111-1111-1111-111111111111";
    // "New " with a space: names are compared without the spaces around them
    private static final String VANTACORE_PROJECT = """
        {"id":"x","type":"ProjectResult","resource":{"id":"%s","name":"Shop","prefix":"SH",
          "statuses":[{"id":"00000000-0000-0000-0000-00000000000a","name":"New ","color":"#fff","isDone":false},
                      {"id":"00000000-0000-0000-0000-00000000000b","name":"In progress","isDone":false},
                      {"id":"00000000-0000-0000-0000-00000000000c","name":"Unused","isDone":false}],
          "issueTypes":[{"id":"00000000-0000-0000-0000-000000000001","name":"Story","workflow":[
                          {"statusId":"00000000-0000-0000-0000-00000000000a"},{"statusId":"00000000-0000-0000-0000-00000000000b"}]},
                        {"id":"00000000-0000-0000-0000-000000000002","name":"Epic","workflow":[]}]}}
        """.formatted(PROJECT);
    private static final String WORK_ITEM_TYPES = """
        {"count":2,"value":[
          {"name":"User Story","isDisabled":false,"states":[{"name":"New"},{"name":"Active"},{"name":"Removed"}],
           "fieldInstances":[{"referenceName":"Microsoft.VSTS.Scheduling.StoryPoints"}]},
          {"name":"Old type","isDisabled":true,"states":[]}]}
        """;
    private static final String VALID = """
        types:
              Story: { workItemType: User Story, estimateField: Microsoft.VSTS.Scheduling.StoryPoints }
            ignoredTypes: [Epic]
            states: { New: New, In progress: Active }
        """;

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management");

    @TempDir
    Path directory;

    private HttpServer server;
    private int azureStatus = 200;

    @BeforeEach
    void startServer() throws Exception {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/", exchange -> {
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            String basic = "Basic " + Base64.getEncoder().encodeToString(":azure-secret".getBytes(StandardCharsets.UTF_8));
            int status;
            String body;
            switch (exchange.getRequestURI().getRawPath()) {
                case "/vc/api/project/" + PROJECT -> {
                    status = "Bearer vc-secret".equals(authorization) ? 200 : 401;
                    body = VANTACORE_PROJECT;
                }
                case "/org/My%20project/_apis/wit/workitemtypes" -> {
                    status = basic.equals(authorization) ? this.azureStatus : 401;
                    body = WORK_ITEM_TYPES;
                }
                default -> {
                    status = 404;
                    body = "{}";
                }
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        this.server.start();
        deleteQueues();
    }

    @AfterEach
    void stopServer() {
        this.server.stop(0);
    }

    @Test
    void declaresQueuesThatReceiveTheEventsOfVantaCore() throws Exception {
        try (ConfigurableApplicationContext ignored = start(VALID); Connection connection = broker(); Channel channel = connection.createChannel()) {
            // the declaration of VantaCore must be compatible, whoever comes first
            channel.exchangeDeclare("vantacore.events", "topic", true, false, null);
            for (String type : new String[] {"ticket.created", "project.settings-changed", "sprint.started"}) {
                channel.basicPublish("vantacore.events", type, null, type.getBytes(StandardCharsets.UTF_8));
            }

            assertThat(next(channel)).isEqualTo("ticket.created");
            assertThat(next(channel)).isEqualTo("project.settings-changed");
            assertThat(next(channel)).isNull();
            assertThat(channel.queueDeclarePassive("azure-devops-mirror.failed").getMessageCount()).isZero();
        }
    }

    @Test
    void keepsItsStateBetweenRestarts() throws Exception {
        UUID ticket = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        try (ConfigurableApplicationContext context = start(VALID)) {
            MirrorState state = context.getBean(MirrorState.class);
            state.save(new MirroredTicket(ticket, UUID.fromString(PROJECT), 7, 10));
            state.save(new MirroredTicket(ticket, UUID.fromString(PROJECT), 7, 12));
            state.markProcessed(event, Instant.parse("2026-01-01T00:00:00Z"));
            state.markProcessed(event, Instant.parse("2026-01-01T00:00:00Z"));
        }
        try (ConfigurableApplicationContext context = start(VALID)) {
            MirrorState state = context.getBean(MirrorState.class);
            assertThat(state.find(ticket)).contains(new MirroredTicket(ticket, UUID.fromString(PROJECT), 7, 12));
            assertThat(state.find(UUID.randomUUID())).isEmpty();
            assertThat(state.isProcessed(event)).isTrue();
            assertThat(state.purgeProcessed(Instant.parse("2026-01-02T00:00:00Z"))).isOne();
            assertThat(state.isProcessed(event)).isFalse();
        }
    }

    @Test
    void reportsEveryProblemOfTheMappingAndDeclaresNothing() throws Exception {
        InvalidMirrorConfigException exception = failure("""
            types:
                  Story: { workItemType: User Story, estimateField: Custom.Nope }
                  Ghost: { workItemType: Feature }
                states: { New: Opened }
                onDelete: { state: Trash }
            """);

        assertThat(exception.problems()).containsExactlyInAnyOrder(
            "project \"Shop\": VantaCore has no issue type \"Ghost\"",
            "project \"Shop\": the issue type \"Epic\" is neither in types nor in ignoredTypes",
            "project \"Shop\": the work item type \"User Story\" has no field \"Custom.Nope\"",
            "project \"Shop\": the work item type \"User Story\" has no state \"Trash\" (used by onDelete), it has \"New\", \"Active\", \"Removed\"",
            "project \"Shop\": the work item type \"User Story\" has no state \"Opened\" (used by the status \"New\"), it has \"New\", \"Active\", \"Removed\"",
            "project \"Shop\": the status \"In progress\" of the issue type \"Story\" has no state"
        );
        try (Connection connection = broker()) {
            // the broker closes the channel along with the error
            Channel channel = connection.createChannel();
            assertThat(catchThrowableOfType(() -> channel.queueDeclarePassive("azure-devops-mirror"), java.io.IOException.class)).isNotNull();
        }
    }

    @Test
    void explainsARejectedToken() throws Exception {
        this.azureStatus = 203;

        assertThat(failure(VALID).problems()).containsExactly("Azure DevOps project \"My project\": Azure DevOps rejected the access token (HTTP 203)");
    }

    private InvalidMirrorConfigException failure(String mapping) {
        return catchThrowableOfType(() -> start(mapping).close(), InvalidMirrorConfigException.class);
    }

    private ConfigurableApplicationContext start(String mapping) throws Exception {
        String url = "http://127.0.0.1:" + this.server.getAddress().getPort();
        Path config = this.directory.resolve("mirror.yml");
        Files.writeString(config, """
            vantacore: { baseUrl: "%s/vc/", accessToken: "${VC_TOKEN}" }
            projects:
              - id: %s
                azure: { organizationUrl: "%s/org", project: My project, accessToken: "${ADO_TOKEN}" }
                %s
            """.formatted(url, PROJECT, url, mapping.strip()));

        return SpringApplication.run(Application.class,
            "--mirror.config-file=" + config, "--MIRROR_STATE_DIR=" + this.directory, "--RABBITMQ_DSN=" + RABBIT.getAmqpUrl(),
            "--VC_TOKEN=vc-secret", "--ADO_TOKEN=azure-secret");
    }

    private static Connection broker() throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setUri(RABBIT.getAmqpUrl());

        return factory.newConnection();
    }

    private static void deleteQueues() throws Exception {
        try (Connection connection = broker(); Channel channel = connection.createChannel()) {
            channel.queueDelete("azure-devops-mirror");
            channel.queueDelete("azure-devops-mirror.failed");
        }
    }

    private static String next(Channel channel) throws Exception {
        for (int i = 0; i < 20; i++) {
            GetResponse response = channel.basicGet("azure-devops-mirror", true);
            if (response != null) {
                return new String(response.getBody(), StandardCharsets.UTF_8);
            }
            Thread.sleep(25);
        }
        return null;
    }
}
