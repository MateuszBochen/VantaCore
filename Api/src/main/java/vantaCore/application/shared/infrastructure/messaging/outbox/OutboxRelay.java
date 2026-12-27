package vantaCore.application.shared.infrastructure.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vantaCore.application.shared.application.messaging.MessagePublisherInterface;
import vantaCore.application.shared.application.messaging.OutboxMessage;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Publishes pending outbox rows to the broker, oldest first (ADR-003).

 Each run locks a batch with FOR UPDATE SKIP LOCKED (so several API instances never publish the
 same row), publishes row by row and marks a row published only after the broker confirmed it. The
 first failure stops the batch - later rows must not overtake it - records attempts/last_error on
 that row and pauses the relay with exponential backoff (per instance, in memory: the failing head
 row blocks everything behind it anyway). Delivery is at-least-once: a crash between publish and
 commit republishes the row, consumers dedupe by eventId. */
@Component
@ConditionalOnProperty(name = "app.messaging.enabled", havingValue = "true")
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private static final Duration BASE_BACKOFF = Duration.ofSeconds(1);

    // sequence is assigned by the database on insert, so it's merged into the envelope here.
    private static final String SELECT_PENDING = """
        SELECT sequence, event_id, type, attempts, jsonb_set(payload, '{sequence}', to_jsonb(sequence))::text AS payload
        FROM outbox_events
        WHERE published_at IS NULL
        ORDER BY sequence
        LIMIT ?
        FOR UPDATE SKIP LOCKED
        """;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final MessagePublisherInterface publisher;
    private final int batchSize;
    private final Duration maxBackoff;

    private volatile Instant pausedUntil = Instant.MIN;

    public OutboxRelay(
        JdbcTemplate jdbcTemplate,
        TransactionTemplate transactionTemplate,
        MessagePublisherInterface publisher,
        @Value("${app.messaging.relay-batch-size:100}") int batchSize,
        @Value("${app.messaging.relay-max-backoff:PT5M}") Duration maxBackoff
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.publisher = publisher;
        this.batchSize = batchSize;
        this.maxBackoff = maxBackoff;
    }

    @Scheduled(
        fixedDelayString = "${app.messaging.relay-interval-ms:500}",
        initialDelayString = "${app.messaging.relay-interval-ms:500}"
    )
    public void relayScheduled() {
        if (Instant.now().isBefore(this.pausedUntil)) {
            return;
        }
        relayOnce();
    }

    /** One batch, ignoring any backoff pause. Returns how many rows were published. */
    public int relayOnce() {
        Integer published = this.transactionTemplate.execute(status -> {
            List<PendingRow> rows = this.jdbcTemplate.query(SELECT_PENDING, (resultSet, rowNumber) -> new PendingRow(
                new OutboxMessage(
                    resultSet.getLong("sequence"),
                    resultSet.getObject("event_id", UUID.class),
                    resultSet.getString("type"),
                    resultSet.getString("payload")
                ),
                resultSet.getInt("attempts")
            ), this.batchSize);

            int count = 0;
            for (PendingRow row : rows) {
                try {
                    this.publisher.publish(row.message());
                } catch (RuntimeException exception) {
                    recordFailure(row, exception);
                    return count;
                }
                this.jdbcTemplate.update("UPDATE outbox_events SET published_at = now() WHERE sequence = ?", row.message().sequence());
                count++;
            }

            this.pausedUntil = Instant.MIN;
            return count;
        });

        return published == null ? 0 : published;
    }

    private void recordFailure(PendingRow row, RuntimeException exception) {
        int attempts = row.attempts() + 1;
        this.jdbcTemplate.update(
            "UPDATE outbox_events SET attempts = ?, last_error = ? WHERE sequence = ?",
            attempts, String.valueOf(exception.getMessage()), row.message().sequence()
        );

        Duration backoff = backoffFor(attempts);
        this.pausedUntil = Instant.now().plus(backoff);
        log.warn(
            "Publishing outbox event {} ({}) failed (attempt {}), relay paused for {}: {}",
            row.message().sequence(), row.message().type(), attempts, backoff, exception.getMessage()
        );
    }

    // 1s, 2s, 4s, ... capped at maxBackoff.
    private Duration backoffFor(int attempts) {
        Duration backoff = BASE_BACKOFF.multipliedBy(1L << Math.min(attempts - 1, 20));
        return backoff.compareTo(this.maxBackoff) > 0 ? this.maxBackoff : backoff;
    }

    private record PendingRow(OutboxMessage message, int attempts) {
    }
}
