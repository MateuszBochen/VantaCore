package vantaCore.connector.azureDevOps;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.github.mateuszbochen.messenger.exception.RecoverableMessageHandlingException;
import io.github.mateuszbochen.messenger.exception.UnrecoverableMessageHandlingException;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.actuate.health.Status;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.RestClient;
import vantaCore.connector.azureDevOps.azure.AzureDevOpsClient;
import vantaCore.connector.azureDevOps.config.MirrorConfigLoader;
import vantaCore.connector.azureDevOps.event.VantaCoreEvent;
import vantaCore.connector.azureDevOps.event.VantaCoreEventHandler;
import vantaCore.connector.azureDevOps.mapping.MappingResolver;
import vantaCore.connector.azureDevOps.mapping.MarkdownRenderer;
import vantaCore.connector.azureDevOps.mapping.WorkItemMapper;
import vantaCore.connector.azureDevOps.monitoring.MirrorMonitor;
import vantaCore.connector.azureDevOps.state.MirrorState;
import vantaCore.connector.azureDevOps.sync.InitialSync;
import vantaCore.connector.azureDevOps.sync.Mirror;
import vantaCore.connector.azureDevOps.sync.TicketSynchronizer;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vantaCore.connector.azureDevOps.FakeApplications.IN_PROGRESS;
import static vantaCore.connector.azureDevOps.FakeApplications.NEW;
import static vantaCore.connector.azureDevOps.FakeApplications.PROJECT;
import static vantaCore.connector.azureDevOps.FakeApplications.STORY;

class VantaCoreEventHandlerTest {

    @TempDir
    Path directory;

    private final ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
    private FakeApplications applications;
    private Mirror mirror;
    private InitialSync sync;
    private VantaCoreEventHandler handler;
    private MirrorMonitor monitor;

    @BeforeEach
    void setUp() throws Exception {
        this.applications = new FakeApplications();
        configure("", "{ state: Removed }");
    }

    @AfterEach
    void tearDown() {
        this.applications.close();
    }

    @Test
    void appliesAnEventOnce() throws Exception {
        String event = this.applications.event("ticket.created", this.applications.ticket("SH-1", STORY, NEW, null), 1);
        handle(event);
        this.applications.writes.clear();

        handle(event);
        assertThat(this.applications.writes).isEmpty();
        assertThat(this.applications.workItems).hasSize(1);
    }

    @Test
    void skipsAnEventOlderThanTheLastOne() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        String older = this.applications.event("ticket.created", ticket, 1);
        // saved at the same instant: only the sequence tells them apart
        this.applications.tickets.get(ticket).put("statusId", IN_PROGRESS);
        handle(this.applications.event("ticket.status-changed", ticket, 2));

        handle(older);
        assertThat(state("SH-1")).isEqualTo("Active");
    }

    @Test
    void skipsTheEventsThatTheInitialSyncAlreadyCovers() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        String older = this.applications.event("ticket.created", ticket, 1);
        this.applications.tickets.get(ticket).putAll(Map.of("statusId", IN_PROGRESS, "changedAt", "2026-01-02T10:00:00.123457Z"));
        this.sync.run(this.mirror.vantaCore(), this.mirror.mappings().get(0));
        this.applications.writes.clear();

        handle(older);
        // what the database rounded is still the same version
        this.applications.tickets.get(ticket).put("changedAt", "2026-01-02T10:00:00.123456789Z");
        handle(this.applications.event("ticket.status-changed", ticket, 2));
        assertThat(this.applications.writes).isEmpty();

        this.applications.tickets.get(ticket).putAll(Map.of("statusId", NEW, "changedAt", "2026-01-02T11:00:00Z"));
        handle(this.applications.event("ticket.status-changed", ticket, 3));
        assertThat(state("SH-1")).isEqualTo("New");
    }

    @Test
    void movesATicketToAnotherParent() throws Exception {
        UUID first = this.applications.ticket("SH-1", STORY, NEW, null);
        UUID second = this.applications.ticket("SH-2", STORY, NEW, null);
        UUID child = this.applications.ticket("SH-3", STORY, NEW, first);
        long sequence = 1;
        for (UUID ticket : List.of(first, second, child)) {
            handle(this.applications.event("ticket.created", ticket, sequence++));
        }
        assertThat(this.applications.workItem("SH-3").parent()).isEqualTo(this.applications.id(this.applications.workItem("SH-1")));

        this.applications.tickets.get(child).putAll(Map.of("parentId", second, "changedAt", "2026-01-02T10:00:00Z"));
        handle(this.applications.event("ticket.changed", child, sequence));
        assertThat(this.applications.workItem("SH-3").parent()).isEqualTo(this.applications.id(this.applications.workItem("SH-2")));
    }

    @Test
    void aDeletedTicketStaysDeleted() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        UUID neverMirrored = this.applications.ticket("SH-2", STORY, NEW, null);
        handle(this.applications.event("ticket.created", ticket, 1));
        handle(this.applications.event("ticket.deleted", ticket, 3));
        handle(this.applications.event("ticket.deleted", neverMirrored, 4));
        assertThat(state("SH-1")).isEqualTo("Removed");

        handle(this.applications.event("ticket.changed", ticket, 2));
        handle(this.applications.event("ticket.created", neverMirrored, 2));
        assertThat(state("SH-1")).isEqualTo("Removed");
        assertThat(this.applications.workItems).hasSize(1);
    }

    @Test
    void deletesTheWorkItemWhenConfigured() throws Exception {
        configure("", "{ action: delete }");
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        UUID goneInAzure = this.applications.ticket("SH-2", STORY, NEW, null);
        handle(this.applications.event("ticket.created", ticket, 1));
        handle(this.applications.event("ticket.created", goneInAzure, 2));
        this.applications.workItems.remove(this.applications.id(this.applications.workItem("SH-2")));

        handle(this.applications.event("ticket.deleted", ticket, 3));
        handle(this.applications.event("ticket.deleted", goneInAzure, 4));
        assertThat(this.applications.workItems).isEmpty();
    }

    @Test
    void ignoresItsOwnChanges() throws Exception {
        // Anna causes every event of the fake
        configure(", serviceUser: anna@example.com", "{ state: Removed }");
        handle(this.applications.event("ticket.created", this.applications.ticket("SH-1", STORY, NEW, null), 1));

        assertThat(this.applications.workItems).isEmpty();
        assertThatThrownBy(() -> configure(", serviceUser: nobody@example.com", "{ state: Removed }"))
            .hasMessageContaining("VantaCore has no user with this e-mail");
    }

    @Test
    void looksForAnUnknownUserOnce() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        UUID deletedUser = UUID.randomUUID();
        this.applications.newcomer = Map.entry(UUID.randomUUID(), "anna@example.org");
        this.applications.tickets.get(ticket).put("assigneeIds", List.of(this.applications.newcomer.getKey(), deletedUser));
        int requests = this.applications.vantaCoreRequests;

        handle(this.applications.event("ticket.created", ticket, 1));
        handle(this.applications.event("ticket.changed", ticket, 2));
        assertThat(this.applications.workItem("SH-1").fields).containsEntry("System.AssignedTo", "anna@example.org");
        assertThat(this.applications.vantaCoreRequests).isEqualTo(requests + 1);
    }

    @Test
    void ignoresOtherProjectsAndEventsWithoutATicket() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        handle(this.applications.event("ticket.rollup-recalculated", ticket, 1));
        handle(this.applications.event("ticket.test-cases-changed", ticket, 2));
        handle(this.applications.event("project.settings-changed", ticket, 3));
        this.applications.tickets.get(ticket).put("projectId", UUID.randomUUID());
        handle(this.applications.event("ticket.created", ticket, 4));

        assertThat(this.applications.workItems).isEmpty();
    }

    @Test
    void refusesAStatusThatIsNotMapped() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, UUID.randomUUID(), null);

        assertThatThrownBy(() -> handle(this.applications.event("ticket.created", ticket, 1)))
            .isInstanceOf(UnrecoverableMessageHandlingException.class).hasMessageContaining("SH-1").hasMessageContaining("has no state in the mapping");
    }

    @Test
    void followsAChangeOfTheProjectThatTheMappingCovers() throws Exception {
        // the status was removed and created again
        UUID recreated = UUID.randomUUID();
        UUID ticket = this.applications.ticket("SH-1", STORY, recreated, null);
        this.applications.project = this.applications.project.replace(IN_PROGRESS.toString(), recreated.toString());

        handle(this.applications.event("project.settings-changed", ticket, 1));
        handle(this.applications.event("ticket.created", ticket, 2));
        assertThat(state("SH-1")).isEqualTo("Active");
        assertThat(this.monitor.health().getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void reportsAChangeOfTheProjectThatBreaksTheMapping() throws Exception {
        String original = this.applications.project;
        UUID bug = UUID.randomUUID();
        UUID story = this.applications.ticket("SH-1", STORY, IN_PROGRESS, null);
        UUID ofNewType = this.applications.ticket("SH-2", bug, NEW, null);
        this.applications.project = original.replace("In progress", "Doing")
            .replace("\"issueTypes\":[", "\"issueTypes\":[{\"id\":\"" + bug + "\",\"name\":\"Bug\",\"workflow\":[]},");

        handle(this.applications.event("project.settings-changed", story, 1));
        assertThat(this.monitor.health().getStatus()).isEqualTo(Status.DOWN);
        assertThat(this.monitor.health().getDetails().get("mappingProblems")).asInstanceOf(InstanceOfAssertFactories.LIST).containsExactlyInAnyOrder(
            "project \"Shop\": VantaCore has no status \"In progress\"",
            "project \"Shop\": the issue type \"Bug\" is neither in types nor in ignoredTypes",
            "project \"Shop\": the status \"Doing\" of the issue type \"Story\" has no state");

        // the others are still mirrored, and nothing is skipped silently
        handle(this.applications.event("ticket.created", story, 2));
        assertThat(state("SH-1")).isEqualTo("Active");
        assertThatThrownBy(() -> handle(this.applications.event("ticket.created", ofNewType, 3)))
            .isInstanceOf(UnrecoverableMessageHandlingException.class).hasMessageContaining("is not in the mapping");

        this.applications.project = original;
        handle(this.applications.event("project.settings-changed", story, 4));
        assertThat(this.monitor.health().getStatus()).isEqualTo(Status.UP);
    }

    @Test
    void checksTheMappingLaterDuringAnOutage() throws Exception {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        this.applications.azureStatus = 500;

        assertThatThrownBy(() -> handle(this.applications.event("project.settings-changed", ticket, 1))).isInstanceOf(RecoverableMessageHandlingException.class);
        assertThat(this.monitor.health().getDetails()).containsKey("problem").doesNotContainKey("mappingProblems");
    }

    private String state(String key) {
        return (String) this.applications.workItem(key).fields.get("System.State");
    }

    private void handle(String event) throws Exception {
        this.handler.handle(this.json.readValue(event, VantaCoreEvent.class));
    }

    private void configure(String vantaCoreOptions, String onDelete) throws Exception {
        String url = this.applications.url();
        Path config = this.directory.resolve("mirror.yml");
        Files.writeString(config, """
            vantacore: { baseUrl: "%s/vc", accessToken: vc-secret%s }
            projects:
              - id: %s
                azure: { organizationUrl: "%s/org", project: My project, accessToken: azure-secret }
                types: { Story: { workItemType: User Story } }
                ignoredTypes: [Epic]
                states: { New: New, In progress: Active }
                onDelete: %s
            """.formatted(url, vantaCoreOptions, PROJECT, url, onDelete));

        DriverManagerDataSource dataSource = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).load().migrate();
        HttpGateway http = new HttpGateway(RestClient.builder(), this.json);
        VantaCoreClient vantaCore = new VantaCoreClient(http, this.json);
        AzureDevOpsClient azure = new AzureDevOpsClient(http);
        MirrorState state = new MirrorState(new JdbcTemplate(dataSource));
        TicketSynchronizer synchronizer = new TicketSynchronizer(azure, new WorkItemMapper(new MarkdownRenderer()), state, this.json);
        this.mirror = new Mirror(new MirrorConfigLoader(new StandardEnvironment()), new MappingResolver(vantaCore, azure), vantaCore, config);
        this.mirror.mappings();
        this.sync = new InitialSync(vantaCore, synchronizer);
        this.monitor = new MirrorMonitor(null, new SimpleMeterRegistry());
        this.handler = new VantaCoreEventHandler(this.mirror, synchronizer, state, this.json, this.monitor);
    }
}
