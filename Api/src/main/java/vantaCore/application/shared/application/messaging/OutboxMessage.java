package vantaCore.application.shared.application.messaging;

import java.util.UUID;

/** One outbox row ready to publish: payload is the full event envelope as JSON, with its sequence
 filled in. type is the routing key; eventId is the message id consumers deduplicate on. */
public record OutboxMessage(long sequence, UUID eventId, String type, String payload) {
}
