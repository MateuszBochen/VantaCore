-- Which work item mirrors a ticket, and which version of the ticket it shows.
CREATE TABLE mirrored_ticket (
    ticket_id     UUID PRIMARY KEY,
    project_id    UUID   NOT NULL,
    work_item_id  BIGINT NOT NULL,
    issue_type_id UUID,
    last_sequence BIGINT NOT NULL,
    changed_at    TIMESTAMP(9) WITH TIME ZONE,
    content_hash  VARCHAR(64),
    CONSTRAINT uq_mirrored_ticket_work_item UNIQUE (project_id, work_item_id)
);

-- Mirrored without a link to the parent, which has no work item yet.
CREATE TABLE waiting_for_parent (
    ticket_id        UUID PRIMARY KEY,
    parent_ticket_id UUID NOT NULL
);

CREATE INDEX idx_waiting_for_parent_parent ON waiting_for_parent (parent_ticket_id);

-- Work items being created: a row that is still here after a restart may have one that nobody recorded.
CREATE TABLE pending_creation (
    ticket_id      UUID PRIMARY KEY,
    work_item_type VARCHAR(255) NOT NULL,
    title          VARCHAR(255) NOT NULL,
    started_at     TIMESTAMP(9) WITH TIME ZONE NOT NULL
);

-- Deleted in VantaCore for good: an event that arrives late must not bring the work item back.
CREATE TABLE deleted_ticket (
    ticket_id  UUID PRIMARY KEY,
    deleted_at TIMESTAMP(9) WITH TIME ZONE NOT NULL
);

-- Events are delivered at least once: the ones already applied are skipped. Purged after a while.
CREATE TABLE processed_event (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMP(9) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_processed_event_processed_at ON processed_event (processed_at);
