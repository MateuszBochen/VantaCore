package vantaCore.connector.azureDevOps;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.client.RestClient;
import vantaCore.connector.azureDevOps.FakeApplications.WorkItem;
import vantaCore.connector.azureDevOps.HttpGateway.RemoteException;
import vantaCore.connector.azureDevOps.azure.AzureDevOpsClient;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.config.Secret;
import vantaCore.connector.azureDevOps.mapping.MappingResolver;
import vantaCore.connector.azureDevOps.mapping.MarkdownRenderer;
import vantaCore.connector.azureDevOps.mapping.WorkItemMapper;
import vantaCore.connector.azureDevOps.state.MirrorState;
import vantaCore.connector.azureDevOps.sync.InitialSync;
import vantaCore.connector.azureDevOps.sync.InitialSync.Summary;
import vantaCore.connector.azureDevOps.sync.TicketSynchronizer;
import vantaCore.connector.azureDevOps.sync.TicketSynchronizer.Result;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreClient;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vantaCore.connector.azureDevOps.FakeApplications.ANNA;
import static vantaCore.connector.azureDevOps.FakeApplications.EPIC;
import static vantaCore.connector.azureDevOps.FakeApplications.IN_PROGRESS;
import static vantaCore.connector.azureDevOps.FakeApplications.NEW;
import static vantaCore.connector.azureDevOps.FakeApplications.PROJECT;
import static vantaCore.connector.azureDevOps.FakeApplications.STORY;
import static vantaCore.connector.azureDevOps.FakeApplications.STRANGER;

class InitialSyncTest {

    private FakeApplications applications;
    private MirrorConfig config;
    private MappingResolver resolver;
    private InitialSync sync;

    @BeforeEach
    void setUp() throws Exception {
        this.applications = new FakeApplications();
        String url = this.applications.url();
        this.config = new MirrorConfig(new MirrorConfig.VantaCore(url + "/vc", new Secret("vc-secret"), null), List.of(new MirrorConfig.Project(
            PROJECT, new MirrorConfig.Azure(url + "/org/", "My project", new Secret("azure-secret")),
            Map.of("Story", new MirrorConfig.Type("User Story", "Microsoft.VSTS.Scheduling.StoryPoints", null, null)), Set.of("Epic"),
            Map.of("New", "New", "In progress", "Active"), null, Map.of("anna@example.com", "anna@example.org")
        )));

        DriverManagerDataSource dataSource = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        Flyway.configure().dataSource(dataSource).load().migrate();
        ObjectMapper json = Jackson2ObjectMapperBuilder.json().build();
        HttpGateway http = new HttpGateway(RestClient.builder(), json);
        VantaCoreClient vantaCore = new VantaCoreClient(http, json);
        AzureDevOpsClient azure = new AzureDevOpsClient(http);
        this.resolver = new MappingResolver(vantaCore, azure);
        this.sync = new InitialSync(vantaCore, new TicketSynchronizer(azure, new WorkItemMapper(new MarkdownRenderer()), new MirrorState(new JdbcTemplate(dataSource)), json));
    }

    @AfterEach
    void tearDown() {
        this.applications.close();
    }

    @Test
    void createsWorkItemsWithTheirHierarchy() {
        UUID parent = this.applications.ticket("SH-1", STORY, IN_PROGRESS, null);
        this.applications.tickets.get(parent).put("assigneeIds", List.of(ANNA));
        UUID child = this.applications.ticket("SH-2", STORY, NEW, parent);
        this.applications.ticket("SH-3", STORY, NEW, child);
        UUID epic = this.applications.ticket("SH-4", EPIC, NEW, null);
        this.applications.ticket("SH-5", STORY, NEW, epic);

        assertThat(run()).isEqualTo(new Summary(Map.of(Result.CREATED, 4, Result.IGNORED, 1), 0));

        assertThat(item("SH-1").fields).containsExactlyInAnyOrderEntriesOf(Map.of(
            "System.WorkItemType", "User Story", "System.Title", "SH-1 it's", "System.State", "Active", "System.Description", "<p><strong>SH-1</strong></p>",
            "Microsoft.VSTS.Common.Priority", 2, "Microsoft.VSTS.Scheduling.StoryPoints", 3.0, "System.AssignedTo", "anna@example.org"));
        assertThat(item("SH-1").parent()).isNull();
        assertThat(item("SH-2").parent()).isEqualTo(id("SH-1"));
        assertThat(item("SH-3").parent()).isEqualTo(id("SH-2"));
        // its parent is of an ignored type
        assertThat(item("SH-5").parent()).isNull();
    }

    @Test
    void secondRunWritesNothing() {
        UUID parent = this.applications.ticket("SH-1", STORY, IN_PROGRESS, null);
        this.applications.ticket("SH-2", STORY, NEW, parent);
        run();
        this.applications.writes.clear();

        assertThat(run().results()).isEqualTo(Map.of(Result.UNCHANGED, 2));
        assertThat(this.applications.writes).isEmpty();
    }

    @Test
    void appliesWhatChangedSinceTheLastRun() {
        UUID first = this.applications.ticket("SH-1", STORY, NEW, null);
        UUID second = this.applications.ticket("SH-2", STORY, NEW, null);
        UUID child = this.applications.ticket("SH-3", STORY, NEW, first);
        this.applications.tickets.get(child).put("assigneeIds", List.of(ANNA));
        run();
        this.applications.tickets.get(child).putAll(Map.of("parentId", second, "statusId", IN_PROGRESS, "assigneeIds", List.of(), "changedAt", "2026-01-02T10:00:00Z"));

        assertThat(run().results()).isEqualTo(Map.of(Result.UNCHANGED, 2, Result.UPDATED, 1));
        assertThat(item("SH-3").parent()).isEqualTo(id("SH-2"));
        assertThat(item("SH-3").fields).containsEntry("System.State", "Active").containsEntry("System.AssignedTo", "");

        this.applications.tickets.get(child).put("parentId", null);
        run();
        assertThat(item("SH-3").parent()).isNull();
    }

    @Test
    void ignoresAVersionOlderThanTheMirroredOne() {
        UUID ticket = this.applications.ticket("SH-1", STORY, IN_PROGRESS, null);
        run();
        this.applications.tickets.get(ticket).putAll(Map.of("statusId", NEW, "changedAt", "2025-12-31T10:00:00Z"));

        assertThat(run().results()).isEqualTo(Map.of(Result.STALE, 1));
        assertThat(item("SH-1").fields).containsEntry("System.State", "Active");
    }

    @Test
    void findsTheWorkItemWhoseCreationGotNoAnswer() {
        this.applications.ticket("SH-1", STORY, IN_PROGRESS, null);
        this.applications.loseNextAnswer = true;

        assertThatThrownBy(this::run).isInstanceOf(RemoteException.class);
        assertThat(this.applications.workItems).hasSize(1);

        assertThat(run().results()).isEqualTo(Map.of(Result.UPDATED, 1));
        assertThat(this.applications.workItems).hasSize(1);
        assertThat(item("SH-1").fields).containsEntry("System.State", "Active");
    }

    @Test
    void mirrorsWithoutAnUnknownAssigneeAndTriesAgainNextTime() {
        UUID ticket = this.applications.ticket("SH-1", STORY, NEW, null);
        this.applications.tickets.get(ticket).put("assigneeIds", List.of(STRANGER));

        assertThat(run()).isEqualTo(new Summary(Map.of(Result.CREATED, 1), 0));
        assertThat(item("SH-1").fields).doesNotContainKey("System.AssignedTo");
        assertThat(run().results()).isEqualTo(Map.of(Result.UPDATED, 1));
    }

    @Test
    void continuesAfterARefusedTicketAndRepairsItNextTime() {
        UUID parent = this.applications.ticket("SH-1", STORY, NEW, null);
        this.applications.ticket("SH-2", STORY, NEW, parent);
        this.applications.refusals.add(400);

        assertThat(run()).isEqualTo(new Summary(Map.of(Result.CREATED, 1), 1));
        assertThat(item("SH-2").parent()).isNull();

        assertThat(run()).isEqualTo(new Summary(Map.of(Result.CREATED, 1, Result.UPDATED, 1), 0));
        assertThat(item("SH-2").parent()).isEqualTo(id("SH-1"));
    }

    @Test
    void waitsWhenAskedToSlowDownAndStopsWhenAccessIsLost() {
        this.applications.ticket("SH-1", STORY, NEW, null);
        this.applications.refusals.addAll(List.of(429, 429));
        assertThat(run().results()).isEqualTo(Map.of(Result.CREATED, 1));

        this.applications.ticket("SH-2", STORY, NEW, null);
        this.applications.refusals.add(401);
        assertThatThrownBy(this::run).isInstanceOf(RemoteException.class).hasMessageContaining("rejected the access token");
    }

    @Test
    void readsEveryPageAgainWhenATicketWasMissed() {
        for (int i = 1; i <= 230; i++) {
            UUID id = this.applications.ticket("SH-" + i, STORY, NEW, null);
            if (i == 150) {
                this.applications.hiddenOnce = id;
            }
        }

        assertThat(run().results()).isEqualTo(Map.of(Result.CREATED, 230));
        assertThat(this.applications.workItems).hasSize(230);
    }

    private Summary run() {
        return this.sync.run(this.config.vantacore(), this.resolver.resolve(this.config).get(0));
    }

    private WorkItem item(String key) {
        return this.applications.workItem(key);
    }

    private long id(String key) {
        return this.applications.id(item(key));
    }
}
