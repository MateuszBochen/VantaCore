package vantaCore.connector.azureDevOps;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.GetResponse;
import io.github.mateuszbochen.messenger.command.CommandIo;
import io.github.mateuszbochen.messenger.spring.Messenger;
import io.github.mateuszbochen.messenger.stamp.ErrorDetailsStamp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import vantaCore.connector.azureDevOps.event.EventConsumer;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static vantaCore.connector.azureDevOps.FakeApplications.IN_PROGRESS;
import static vantaCore.connector.azureDevOps.FakeApplications.NEW;
import static vantaCore.connector.azureDevOps.FakeApplications.STORY;

/** The application that follows the events, published the way VantaCore does. */
class EventConsumerTest extends ApplicationTestCase {

    private static final String QUEUE = "azure-devops-mirror";
    private static final String FAILED = "azure-devops-mirror.failed";

    private Connection connection;
    private Channel channel;
    private ConfigurableApplicationContext context;
    private CompletableFuture<Void> application;

    @BeforeEach
    void follow() throws Exception {
        this.connection = broker();
        this.channel = this.connection.createChannel();
        this.applications.ticket("SH-1", STORY, NEW, null);
        this.context = SpringApplication.run(Application.class, arguments(VALID, "--messenger.transports.events.retry-strategy.delay=50ms"));
        assertThat(this.context.getBean(MirrorStarter.class).isReadyToFollow()).isTrue();
        this.application = CompletableFuture.runAsync(this.context.getBean(EventConsumer.class)::consume);
        assertThat(this.applications.workItems).hasSize(1);
    }

    @AfterEach
    void stop() throws Exception {
        this.context.close();
        // the worker ended before the context was closed
        this.application.get(10, TimeUnit.SECONDS);
        this.connection.close();
    }

    @Test
    void appliesTheEventsWithoutAskingVantaCore() throws Exception {
        int requests = this.applications.vantaCoreRequests;
        UUID ticket = this.applications.ticket("SH-2", STORY, NEW, null);
        publish("ticket.created", ticket, 1);
        waitUntil(() -> this.applications.workItems.size() == 2);

        this.applications.tickets.get(ticket).putAll(Map.of("statusId", IN_PROGRESS, "changedAt", "2026-01-02T10:00:00Z"));
        publish("ticket.status-changed", ticket, 2);
        waitUntil(() -> "Active".equals(this.applications.workItem("SH-2").fields.get("System.State")));

        publish("ticket.deleted", ticket, 3);
        waitUntil(() -> "New".equals(this.applications.workItem("SH-2").fields.get("System.State")));

        assertThat(this.applications.vantaCoreRequests).isEqualTo(requests);
        assertThat(this.channel.messageCount(QUEUE)).isZero();
        assertThat(this.channel.messageCount(FAILED)).isZero();
    }

    @Test
    void waitsForTheEndOfAnOutage() throws Exception {
        // more often than the usual 3 retries
        this.applications.refusals.addAll(List.of(500, 500, 401, 500, 500, 500));
        publish("ticket.created", this.applications.ticket("SH-2", STORY, NEW, null), 1);

        waitUntil(() -> get("health").statusCode() == 503);
        assertThat(get("health").body()).contains("\"problem\":\"Azure DevOps ").contains("\"since\"").doesNotContain("secret");
        waitUntil(() -> this.applications.workItems.size() == 2);
        waitUntil(() -> get("health").statusCode() == 200);
        assertThat(this.channel.messageCount(FAILED)).isZero();
        assertThat(get("prometheus").body())
            .contains("mirror_events_handled_total{outcome=\"postponed\"} 6.0").contains("mirror_events_handled_total{outcome=\"created\"} 1.0")
            .contains("mirror_last_sequence 1.0").contains("mirror_events_waiting 0.0").contains("mirror_events_failed 0.0");
    }

    @Test
    void linksAChildThatCameBeforeItsParent() throws Exception {
        UUID parent = this.applications.ticket("SH-2", STORY, NEW, null);
        UUID child = this.applications.ticket("SH-3", STORY, NEW, parent);
        this.applications.refusals.add(500);
        publish("ticket.created", parent, 1);
        publish("ticket.created", child, 2);

        waitUntil(() -> this.applications.workItems.size() == 3 && this.applications.workItem("SH-3").parent() != null);
        assertThat(this.applications.workItem("SH-3").parent()).isEqualTo(this.applications.id(this.applications.workItem("SH-2")));
    }

    @Test
    void keepsARefusedEventForLater() throws Exception {
        this.applications.refusals.add(400);
        publish("ticket.created", this.applications.ticket("SH-2", STORY, NEW, null), 1);
        publish("ticket.created", this.applications.ticket("SH-3", STORY, NEW, null), 2);

        waitUntil(() -> this.channel.messageCount(FAILED) == 1 && this.applications.workItems.size() == 2);
        assertThat(this.applications.workItem("SH-3")).isNotNull();
        assertThat(get("health").statusCode()).isEqualTo(200);
        assertThat(get("health").body()).contains("\"failedEvents\":1");
        // the reason goes along with the event
        GetResponse failed = this.channel.basicGet(FAILED, false);
        assertThat(failed.getProps().getHeaders().get("X-Message-Stamp-" + ErrorDetailsStamp.class.getName()).toString())
            .contains("ticket.created SH-2 (sequence 1): Azure DevOps answered with HTTP 400: refused");
        this.channel.basicReject(failed.getEnvelope().getDeliveryTag(), true);
        waitUntil(() -> this.channel.messageCount(FAILED) == 1);

        this.context.getBean(Messenger.class).createConsole(CommandIo.system()).run("messenger:failed:retry", "--force");
        assertThat(this.applications.workItem("SH-2")).isNotNull();
        assertThat(this.channel.messageCount(FAILED)).isZero();
    }

    @Test
    void setsAsideWhatIsNotAnEvent() throws Exception {
        this.channel.basicPublish("vantacore.events", "ticket.created", null, "{nonsense".getBytes(StandardCharsets.UTF_8));
        publish("ticket.created", this.applications.ticket("SH-2", STORY, NEW, null), 1);

        waitUntil(() -> this.applications.workItems.size() == 2 && this.channel.messageCount(FAILED) == 1);
    }

    private HttpResponse<String> get(String endpoint) throws Exception {
        String url = "http://127.0.0.1:" + this.context.getEnvironment().getProperty("local.server.port") + "/actuator/" + endpoint;

        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private void publish(String type, UUID ticket, long sequence) throws Exception {
        AMQP.BasicProperties properties = new AMQP.BasicProperties.Builder().contentType("application/json").deliveryMode(2)
            .messageId(UUID.randomUUID().toString()).headers(Map.of("x-vantacore-sequence", sequence)).build();
        this.channel.basicPublish("vantacore.events", type, properties, this.applications.event(type, ticket, sequence).getBytes(StandardCharsets.UTF_8));
    }

    private static void waitUntil(Callable<Boolean> condition) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (!condition.call()) {
            assertThat(Instant.now()).as("time to wait").isBefore(deadline);
            Thread.sleep(25);
        }
    }
}
