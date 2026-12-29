package vantaCore.connector.azureDevOps;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;

/** Runs the whole application, with both REST APIs faked and a real broker. */
@Testcontainers
abstract class ApplicationTestCase {

    static final String PROJECT = "11111111-1111-1111-1111-111111111111";
    static final String VALID = """
        types:
              Story: { workItemType: User Story, estimateField: Microsoft.VSTS.Scheduling.StoryPoints, deletedState: New }
            ignoredTypes: [Epic]
            states: { New: New, In progress: Active }
            onDelete: { state: Nowhere }
        """;

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3-management");

    @TempDir
    Path directory;

    FakeApplications applications;

    @BeforeEach
    void startServer() throws Exception {
        this.applications = new FakeApplications();
        deleteQueues();
    }

    @AfterEach
    void stopServer() {
        this.applications.close();
    }

    /** Without following the events: returns after the initial sync. */
    ConfigurableApplicationContext start(String mapping) throws Exception {
        return SpringApplication.run(Application.class, arguments(mapping, "--mirror.follow-events=false"));
    }

    String[] arguments(String mapping, String option) throws Exception {
        String url = this.applications.url();
        Path config = this.directory.resolve("mirror.yml");
        Files.writeString(config, """
            vantacore: { baseUrl: "%s/vc/", accessToken: "${VC_TOKEN}" }
            projects:
              - id: %s
                azure: { organizationUrl: "%s/org", project: My project, accessToken: "${ADO_TOKEN}" }
                %s
            """.formatted(url, PROJECT, url, mapping.strip()));

        return new String[] {
            option, "--server.port=0", "--mirror.config-file=" + config, "--MIRROR_STATE_DIR=" + this.directory, "--RABBITMQ_DSN=" + RABBIT.getAmqpUrl(),
            "--VC_TOKEN=vc-secret", "--ADO_TOKEN=azure-secret"
        };
    }

    static Connection broker() throws Exception {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setUri(RABBIT.getAmqpUrl());

        return factory.newConnection();
    }

    static void deleteQueues() throws Exception {
        try (Connection connection = broker(); Channel channel = connection.createChannel()) {
            channel.queueDelete("azure-devops-mirror");
            channel.queueDelete("azure-devops-mirror.failed");
        }
    }
}
