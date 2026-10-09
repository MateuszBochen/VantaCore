package vantaCore.application.shared.application.event.envelope;

import java.time.Instant;
import java.util.UUID;

/** The external, versioned contract of a domain event - what leaves the process (outbox/broker) and
 what integrations depend on, as opposed to the plain domain event records, which stay internal and
 free to change. Built once per dispatched event by EventEnvelopeMiddleware, from the event's
 ExternalEventMapping plus who/what caused it (actor, EventCorrelationContext).

 sequence stays null until the event is persisted to the outbox, which assigns the monotonic
 ordering number consumers use to drop stale updates. */
public record EventEnvelope(
    UUID eventId,
    String type,
    int version,
    Instant occurredAt,
    Long sequence,
    EventAggregate aggregate,
    EventActor actor,
    UUID correlationId,
    UUID causationId,
    EventPayload payload
) {
}
