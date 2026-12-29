package vantaCore.connector.azureDevOps;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.GetResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import vantaCore.connector.azureDevOps.config.InvalidMirrorConfigException;
import vantaCore.connector.azureDevOps.state.MirrorState;
import vantaCore.connector.azureDevOps.state.MirrorState.MirroredTicket;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Everything up to the end of the initial sync. */
class MirrorStartupTest extends ApplicationTestCase {

    @Test
    void declaresQueuesThatReceiveTheEventsOfVantaCore() throws Exception {
        this.applications.ticket("SH-1", FakeApplications.STORY, FakeApplications.IN_PROGRESS, null);
        try (ConfigurableApplicationContext context = start(VALID); Connection connection = broker(); Channel channel = connection.createChannel()) {
            // the declaration of VantaCore must be compatible, whoever comes first
            channel.exchangeDeclare("vantacore.events", "topic", true, false, null);
            for (String type : new String[] {"ticket.created", "project.settings-changed", "sprint.started"}) {
                channel.basicPublish("vantacore.events", type, null, type.getBytes(StandardCharsets.UTF_8));
            }

            assertThat(next(channel)).isEqualTo("ticket.created");
            assertThat(next(channel)).isEqualTo("project.settings-changed");
            assertThat(next(channel)).isNull();
            assertThat(channel.queueDeclarePassive("azure-devops-mirror.failed").getMessageCount()).isZero();
            assertThat(this.applications.workItem("SH-1").fields).containsEntry("System.State", "Active");
            assertThat(SpringApplication.exit(context)).isZero();
        }
    }

    @Test
    void keepsItsStateBetweenRestarts() throws Exception {
        UUID ticket = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        try (ConfigurableApplicationContext context = start(VALID)) {
            MirrorState state = context.getBean(MirrorState.class);
            state.save(new MirroredTicket(ticket, UUID.fromString(PROJECT), 7, null, 10, null, null));
            state.save(new MirroredTicket(ticket, UUID.fromString(PROJECT), 7, FakeApplications.STORY, 12, Instant.parse("2026-01-01T10:00:00.123456Z"), "abc"));
            state.markProcessed(event, Instant.parse("2026-01-01T00:00:00Z"));
            state.markProcessed(event, Instant.parse("2026-01-01T00:00:00Z"));
        }
        try (ConfigurableApplicationContext context = start(VALID)) {
            MirrorState state = context.getBean(MirrorState.class);
            assertThat(state.find(ticket)).contains(new MirroredTicket(ticket, UUID.fromString(PROJECT), 7, FakeApplications.STORY, 12, Instant.parse("2026-01-01T10:00:00.123456Z"), "abc"));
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
            "project \"Shop\": the work item type \"User Story\" has no state \"Trash\" (used by deleted tickets), it has \"New\", \"Active\", \"Removed\"",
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
    void failsWhenATicketIsNotMirrored() throws Exception {
        this.applications.ticket("SH-1", FakeApplications.STORY, FakeApplications.NEW, null);
        this.applications.refusals.add(400);

        assertThat(SpringApplication.exit(start(VALID))).isOne();
    }

    @Test
    void explainsARejectedToken() throws Exception {
        this.applications.azureStatus = 203;

        assertThat(failure(VALID).problems()).containsExactly("Azure DevOps project \"My project\": Azure DevOps rejected the access token (HTTP 203)");
    }

    private InvalidMirrorConfigException failure(String mapping) {
        return catchThrowableOfType(() -> start(mapping).close(), InvalidMirrorConfigException.class);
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
