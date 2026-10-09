package vantaCore.application.shared.application.event.envelope;

import java.util.UUID;

/** userId is null for SYSTEM events raised outside any authenticated context (scheduled jobs,
 unauthenticated inbound webhooks). */
public record EventActor(ActorType type, UUID userId) {
}
