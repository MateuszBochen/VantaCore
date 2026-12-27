package vantaCore.application.shared.infrastructure.messaging.outbox;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.event.envelope.EventEnvelopeSinkInterface;

import java.sql.Timestamp;

/** Transactional outbox writer (ADR-003): inserts every event envelope into outbox_events on the
 dispatching thread - so inside the command's transaction (JdbcTemplate joins it) and committed or
 rolled back together with the change that raised the event. The relay publishes the rows later.

 Unlike envelope building, a failure here propagates and fails the operation: swallowing it would
 lose the event for good. Only registered with app.messaging.enabled=true - without any sink,
 EventEnvelopeMiddleware doesn't build envelopes at all. */
@Component
@ConditionalOnProperty(name = "app.messaging.enabled", havingValue = "true")
public class OutboxEventSink implements EventEnvelopeSinkInterface {

    private static final String INSERT = """
        INSERT INTO outbox_events (event_id, type, aggregate_type, aggregate_id, payload, occurred_at)
        VALUES (?, ?, ?, ?, ?::jsonb, ?)
        """;

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public OutboxEventSink(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void accept(EventEnvelope envelope) {
        this.jdbcTemplate.update(
            INSERT,
            envelope.eventId(),
            envelope.type(),
            envelope.aggregate().type(),
            envelope.aggregate().id(),
            toJson(envelope),
            Timestamp.from(envelope.occurredAt())
        );
    }

    private String toJson(EventEnvelope envelope) {
        try {
            return this.objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize event envelope " + envelope.type() + " for the outbox", exception);
        }
    }
}
