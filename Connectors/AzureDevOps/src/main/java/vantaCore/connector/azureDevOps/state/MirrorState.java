package vantaCore.connector.azureDevOps.state;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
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
            "SELECT ticket_id, project_id, work_item_id, issue_type_id, last_sequence, changed_at, content_hash FROM mirrored_ticket WHERE ticket_id = ?",
            (row, number) -> new MirroredTicket(
                row.getObject("ticket_id", UUID.class),
                row.getObject("project_id", UUID.class),
                row.getLong("work_item_id"),
                row.getObject("issue_type_id", UUID.class),
                row.getLong("last_sequence"),
                Optional.ofNullable(row.getTimestamp("changed_at")).map(Timestamp::toInstant).orElse(null),
                row.getString("content_hash")
            ),
            ticketId
        ).stream().findFirst();
    }

    /** Also ends the creation of the work item, if one was started. */
    @Transactional
    public void save(MirroredTicket ticket) {
        this.jdbcTemplate.update(
            "MERGE INTO mirrored_ticket (ticket_id, project_id, work_item_id, issue_type_id, last_sequence, changed_at, content_hash) KEY (ticket_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
            ticket.ticketId(), ticket.projectId(), ticket.workItemId(), ticket.issueTypeId(), ticket.lastSequence(),
            ticket.changedAt() == null ? null : Timestamp.from(ticket.changedAt()), ticket.contentHash()
        );
        this.jdbcTemplate.update("DELETE FROM pending_creation WHERE ticket_id = ?", ticket.ticketId());
    }

    public boolean isMirrored(UUID projectId, long workItemId) {
        return exists("SELECT count(*) FROM mirrored_ticket WHERE project_id = ? AND work_item_id = ?", projectId, workItemId);
    }

    /** Remembers that the work item of a ticket has to be linked once its parent has one. */
    public void waitForParent(UUID ticketId, UUID parentTicketId) {
        this.jdbcTemplate.update("MERGE INTO waiting_for_parent (ticket_id, parent_ticket_id) KEY (ticket_id) VALUES (?, ?)", ticketId, parentTicketId);
    }

    public void stopWaitingForParent(UUID ticketId) {
        this.jdbcTemplate.update("DELETE FROM waiting_for_parent WHERE ticket_id = ?", ticketId);
    }

    public List<UUID> findWaitingFor(UUID parentTicketId) {
        return this.jdbcTemplate.queryForList("SELECT ticket_id FROM waiting_for_parent WHERE parent_ticket_id = ?", UUID.class, parentTicketId);
    }

    /** Remembers that a work item is about to be created, in case the answer never arrives. */
    public void startCreation(PendingCreation creation) {
        this.jdbcTemplate.update(
            "MERGE INTO pending_creation (ticket_id, work_item_type, title, started_at) KEY (ticket_id) VALUES (?, ?, ?, ?)",
            creation.ticketId(), creation.workItemType(), creation.title(), Timestamp.from(creation.startedAt())
        );
    }

    public Optional<PendingCreation> findPendingCreation(UUID ticketId) {
        return this.jdbcTemplate.query(
            "SELECT ticket_id, work_item_type, title, started_at FROM pending_creation WHERE ticket_id = ?",
            (row, number) -> new PendingCreation(
                row.getObject("ticket_id", UUID.class), row.getString("work_item_type"), row.getString("title"), row.getTimestamp("started_at").toInstant()
            ),
            ticketId
        ).stream().findFirst();
    }

    public void cancelCreation(UUID ticketId) {
        this.jdbcTemplate.update("DELETE FROM pending_creation WHERE ticket_id = ?", ticketId);
    }

    public boolean isDeleted(UUID ticketId) {
        return exists("SELECT count(*) FROM deleted_ticket WHERE ticket_id = ?", ticketId);
    }

    public void markDeleted(UUID ticketId, Instant at) {
        this.jdbcTemplate.update("MERGE INTO deleted_ticket (ticket_id, deleted_at) KEY (ticket_id) VALUES (?, ?)", ticketId, Timestamp.from(at));
    }

    public boolean isProcessed(UUID eventId) {
        return exists("SELECT count(*) FROM processed_event WHERE event_id = ?", eventId);
    }

    public void markProcessed(UUID eventId, Instant at) {
        this.jdbcTemplate.update("MERGE INTO processed_event (event_id, processed_at) KEY (event_id) VALUES (?, ?)", eventId, Timestamp.from(at));
    }

    /** Forgets the events processed before the given time. */
    public int purgeProcessed(Instant before) {
        return this.jdbcTemplate.update("DELETE FROM processed_event WHERE processed_at < ?", Timestamp.from(before));
    }

    private boolean exists(String sql, Object... parameters) {
        Integer count = this.jdbcTemplate.queryForObject(sql, Integer.class, parameters);

        return count != null && count > 0;
    }

    /**
     * issueTypeId: null when only the work item is known
     * lastSequence: the outbox sequence of the last event applied, 0 before the first one
     * changedAt: when the mirrored version of the ticket was saved in VantaCore, older versions are stale
     * contentHash: what the work item was last given, null when it isn't known to be complete
     */
    public record MirroredTicket(UUID ticketId, UUID projectId, long workItemId, UUID issueTypeId, long lastSequence, Instant changedAt, String contentHash) {
    }

    public record PendingCreation(UUID ticketId, String workItemType, String title, Instant startedAt) {
    }
}
