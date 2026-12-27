package vantaCore.application.messageBus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import vantaCore.IntegrationTestBase;
import vantaCore.application.messageBus.BusTestFixtures.CapturingSink;
import vantaCore.application.messageBus.BusTestFixtures.FailingCommand;
import vantaCore.application.messageBus.BusTestFixtures.PingCommand;
import vantaCore.application.shared.application.command.CommandBusInterface;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.messaging.MessagePublisherInterface;
import vantaCore.application.shared.application.messaging.OutboxMessage;
import vantaCore.application.shared.infrastructure.messaging.outbox.OutboxCleanupJob;
import vantaCore.application.shared.infrastructure.messaging.outbox.OutboxRelay;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Transactional outbox with messaging enabled: every event envelope lands in outbox_events inside
 the command's transaction - and disappears with it on rollback (VCP-11); the relay publishes the
 rows in order, survives a broker outage, and old published rows get cleaned up (VCP-12). The
 scheduled relay is effectively off (1h interval) - tests drive it with relayOnce(). */
@Import({BusTestFixtures.class, OutboxIntegrationTest.PublisherConfig.class})
@TestPropertySource(properties = {
    "app.messaging.enabled=true",
    "app.messaging.relay-interval-ms=3600000",
    "app.messaging.outbox-cleanup-interval-ms=3600000"
})
class OutboxIntegrationTest extends IntegrationTestBase {

    /** Stands in for the broker: records what it's given, or fails while "down". */
    static final class ControllablePublisher implements MessagePublisherInterface {
        final List<OutboxMessage> published = new CopyOnWriteArrayList<>();
        volatile boolean down;

        @Override
        public void publish(OutboxMessage message) {
            if (this.down) {
                throw new IllegalStateException("broker unavailable");
            }
            this.published.add(message);
        }
    }

    @TestConfiguration
    static class PublisherConfig {
        // @Primary: wins over the real RabbitMqMessagePublisher, which exists too with messaging on.
        @Bean
        @Primary
        ControllablePublisher controllablePublisher() {
            return new ControllablePublisher();
        }
    }

    @Autowired
    private ControllablePublisher publisher;

    @Autowired
    private OutboxRelay relay;

    @Autowired
    private OutboxCleanupJob cleanupJob;

    @Autowired
    private CommandBusInterface commandBus;

    @Autowired
    private CapturingSink sink;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void reset() {
        this.sink.envelopes.clear();
        this.publisher.published.clear();
        this.publisher.down = false;
        this.jdbcTemplate.execute("CREATE TABLE IF NOT EXISTS bus_test_rows (id uuid PRIMARY KEY)");
        // Rows left by earlier tests (shared database) mustn't sit at the head of the queue.
        this.jdbcTemplate.update("UPDATE outbox_events SET published_at = now() WHERE published_at IS NULL");
    }

    @Test
    void relayPublishesPendingRowsInSequenceOrderWithSequenceInPayload() throws Exception {
        this.commandBus.handle(new PingCommand("relay-a"));
        this.commandBus.handle(new PingCommand("relay-b"));

        int published = this.relay.relayOnce();

        assertThat(published).isEqualTo(2);
        assertThat(this.publisher.published).extracting(OutboxMessage::sequence).isSorted();
        OutboxMessage first = this.publisher.published.get(0);
        assertThat(first.type()).isEqualTo("test.ping-handled");
        JsonNode payload = new ObjectMapper().readTree(first.payload());
        assertThat(payload.get("sequence").asLong()).isEqualTo(first.sequence());
        assertThat(payload.get("eventId").asText()).isEqualTo(first.eventId().toString());
        assertThat(payload.at("/payload/data/note").asText()).isEqualTo("relay-a");
        assertThat(pendingCount()).isZero();
    }

    @Test
    void brokerOutageKeepsRowsPendingAndRelayCatchesUpInOrder() throws Exception {
        this.publisher.down = true;
        this.commandBus.handle(new PingCommand("outage-1"));
        this.commandBus.handle(new PingCommand("outage-2"));

        assertThat(this.relay.relayOnce()).isZero();
        assertThat(pendingCount()).isEqualTo(2);
        Map<String, Object> head = this.jdbcTemplate.queryForMap(
            "SELECT attempts, last_error FROM outbox_events WHERE published_at IS NULL ORDER BY sequence LIMIT 1"
        );
        assertThat(head.get("attempts")).isEqualTo(1);
        assertThat(head.get("last_error")).isEqualTo("broker unavailable");

        this.publisher.down = false;
        assertThat(this.relay.relayOnce()).isEqualTo(2);
        assertThat(this.publisher.published).extracting(OutboxMessage::payload)
            .satisfiesExactly(
                payload -> assertThat(payload).contains("outage-1"),
                payload -> assertThat(payload).contains("outage-2")
            );
        assertThat(pendingCount()).isZero();
    }

    @Test
    void cleanupDeletesOnlyOldPublishedRows() throws Exception {
        this.commandBus.handle(new PingCommand("cleanup-old"));
        this.relay.relayOnce();
        this.jdbcTemplate.update("UPDATE outbox_events SET published_at = now() - interval '8 days' WHERE type = 'test.ping-handled' AND payload->'payload'->'data'->>'note' = 'cleanup-old'");
        this.commandBus.handle(new PingCommand("cleanup-recent"));
        this.relay.relayOnce();
        this.commandBus.handle(new PingCommand("cleanup-pending"));

        this.cleanupJob.cleanUp();

        assertThat(countWithNote("cleanup-old")).isZero();
        assertThat(countWithNote("cleanup-recent")).isOne();
        assertThat(countWithNote("cleanup-pending")).isOne();
    }

    private int pendingCount() {
        return this.jdbcTemplate.queryForObject("SELECT count(*) FROM outbox_events WHERE published_at IS NULL", Integer.class);
    }

    private int countWithNote(String note) {
        return this.jdbcTemplate.queryForObject(
            "SELECT count(*) FROM outbox_events WHERE payload->'payload'->'data'->>'note' = ?", Integer.class, note
        );
    }

    @Test
    void storesEveryEventEnvelopeAsPendingOutboxRow() throws Exception {
        this.commandBus.handle(new PingCommand("outbox"));

        EventEnvelope envelope = this.sink.envelopes.stream()
            .filter(candidate -> candidate.type().equals("test.ping-handled"))
            .findFirst()
            .orElseThrow();

        Map<String, Object> row = this.jdbcTemplate.queryForMap(
            "SELECT type, aggregate_type, published_at, attempts, payload->>'eventId' AS payload_event_id, "
                + "payload->'payload'->'data'->>'note' AS note FROM outbox_events WHERE event_id = ?",
            envelope.eventId()
        );
        assertThat(row.get("type")).isEqualTo("test.ping-handled");
        assertThat(row.get("aggregate_type")).isEqualTo("test");
        assertThat(row.get("published_at")).isNull();
        assertThat(row.get("attempts")).isEqualTo(0);
        assertThat(row.get("payload_event_id")).isEqualTo(envelope.eventId().toString());
        assertThat(row.get("note")).isEqualTo("outbox");
    }

    @Test
    void rolledBackCommandLeavesNoOutboxRow() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> this.commandBus.handle(new FailingCommand(id)))
            .isInstanceOf(IllegalStateException.class);

        // The envelope was built (and handed to the outbox) before the handler failed...
        EventEnvelope envelope = this.sink.envelopes.stream()
            .filter(candidate -> candidate.type().equals("test.failing-row-written"))
            .findFirst()
            .orElseThrow();
        // ...but its row went away with the rolled-back transaction.
        Integer rows = this.jdbcTemplate.queryForObject(
            "SELECT count(*) FROM outbox_events WHERE event_id = ?", Integer.class, envelope.eventId()
        );
        assertThat(rows).isZero();
    }

    @Test
    void outboxRowsKeepDispatchOrder() throws Exception {
        this.commandBus.handle(new PingCommand("nested-order"));

        Long pingSequence = sequenceOf("test.ping-handled");
        Long nestedSequence = sequenceOf("test.nested-handled");
        assertThat(nestedSequence).isGreaterThan(pingSequence);
    }

    private Long sequenceOf(String type) {
        UUID eventId = this.sink.envelopes.stream()
            .filter(candidate -> candidate.type().equals(type))
            .findFirst()
            .orElseThrow()
            .eventId();
        return this.jdbcTemplate.queryForObject("SELECT sequence FROM outbox_events WHERE event_id = ?", Long.class, eventId);
    }
}
