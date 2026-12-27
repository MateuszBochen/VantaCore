package vantaCore.application.shared.infrastructure.messaging.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;

/** Deletes outbox rows published longer ago than app.messaging.outbox-retention (default 7 days) -
 kept that long only for troubleshooting. Pending rows are never touched. */
@Component
@ConditionalOnProperty(name = "app.messaging.enabled", havingValue = "true")
public class OutboxCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxCleanupJob.class);

    private final JdbcTemplate jdbcTemplate;
    private final Duration retention;

    public OutboxCleanupJob(
        JdbcTemplate jdbcTemplate,
        @Value("${app.messaging.outbox-retention:P7D}") Duration retention
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.retention = retention;
    }

    @Scheduled(fixedDelayString = "${app.messaging.outbox-cleanup-interval-ms:3600000}")
    public void cleanUp() {
        int deleted = this.jdbcTemplate.update(
            "DELETE FROM outbox_events WHERE published_at IS NOT NULL AND published_at < ?",
            Timestamp.from(Instant.now().minus(this.retention))
        );
        if (deleted > 0) {
            log.info("Deleted {} published outbox event(s) older than {}", deleted, this.retention);
        }
    }
}
