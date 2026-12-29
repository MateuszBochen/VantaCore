-- Which work item mirrors a ticket, and the outbox sequence of the last event applied to it.
CREATE TABLE mirrored_ticket (
    ticket_id     UUID PRIMARY KEY,
    project_id    UUID   NOT NULL,
    work_item_id  BIGINT NOT NULL,
    last_sequence BIGINT NOT NULL,
    CONSTRAINT uq_mirrored_ticket_work_item UNIQUE (project_id, work_item_id)
);

-- Events are delivered at least once: the ones already applied are skipped. Purged after a while.
CREATE TABLE processed_event (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_processed_event_processed_at ON processed_event (processed_at);
