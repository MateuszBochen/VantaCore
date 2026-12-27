-- Transactional outbox (ADR-003): every domain event's external envelope is inserted here in the same
-- transaction as the change that raised it (OutboxEventSink), then a relay publishes pending rows to
-- the broker in sequence order and marks them published. Written only when app.messaging.enabled.
--   sequence     - monotonic order; consumers use it to drop stale updates (envelope.sequence)
--   event_id     - the envelope's eventId; unique so a re-insert can't duplicate an event, and the
--                  broker message-id consumers deduplicate on
--   type         - routing key (e.g. ticket.status-changed)
--   payload      - the whole envelope as JSON
--   published_at - NULL while pending
--   attempts / last_error - relay bookkeeping for failed publishes
CREATE TABLE outbox_events (
    sequence bigserial NOT NULL,
    event_id uuid NOT NULL,
    type character varying(150) NOT NULL,
    aggregate_type character varying(100) NOT NULL,
    aggregate_id uuid,
    payload jsonb NOT NULL,
    occurred_at timestamp(6) with time zone NOT NULL,
    published_at timestamp(6) with time zone,
    attempts integer NOT NULL DEFAULT 0,
    last_error text,
    CONSTRAINT outbox_events_pkey PRIMARY KEY (sequence),
    CONSTRAINT outbox_events_event_id_key UNIQUE (event_id)
);

-- The relay's only hot query: pending rows in order.
CREATE INDEX idx_outbox_events_pending ON outbox_events (sequence) WHERE published_at IS NULL;
