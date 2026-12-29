package vantaCore.connector.azureDevOps.state;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** What the mirror has to remember between two events. */
@Repository
public class MirrorState {

    private final JdbcTemplate jdbcTemplate;

    public MirrorState(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<MirroredTicket> find(UUID ticketId) {
        return this.jdbcTemplate.query(
            "SELECT ticket_id, project_id, work_item_id, last_sequence FROM mirrored_ticket WHERE ticket_id = ?",
            (row, number) -> new MirroredTicket(
                row.getObject("ticket_id", UUID.class), row.getObject("project_id", UUID.class), row.getLong("work_item_id"), row.getLong("last_sequence")
            ),
            ticketId
        ).stream().findFirst();
    }

    public void save(MirroredTicket ticket) {
        this.jdbcTemplate.update(
            "MERGE INTO mirrored_ticket (ticket_id, project_id, work_item_id, last_sequence) KEY (ticket_id) VALUES (?, ?, ?, ?)",
            ticket.ticketId(), ticket.projectId(), ticket.workItemId(), ticket.lastSequence()
        );
    }

    public boolean isProcessed(UUID eventId) {
        Integer count = this.jdbcTemplate.queryForObject("SELECT count(*) FROM processed_event WHERE event_id = ?", Integer.class, eventId);

        return count != null && count > 0;
    }

    public void markProcessed(UUID eventId, Instant at) {
        this.jdbcTemplate.update("MERGE INTO processed_event (event_id, processed_at) KEY (event_id) VALUES (?, ?)", eventId, Timestamp.from(at));
    }

    /** Forgets the events processed before the given time. */
    public int purgeProcessed(Instant before) {
        return this.jdbcTemplate.update("DELETE FROM processed_event WHERE processed_at < ?", Timestamp.from(before));
    }

    /** lastSequence: the outbox sequence of the last event applied, older ones are stale */
    public record MirroredTicket(UUID ticketId, UUID projectId, long workItemId, long lastSequence) {
    }
}
