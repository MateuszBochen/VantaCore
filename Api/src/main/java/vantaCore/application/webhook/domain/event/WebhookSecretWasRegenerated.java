package vantaCore.application.webhook.domain.event;

import java.util.UUID;

/** Only that it happened - never the new secret. */
public record WebhookSecretWasRegenerated(UUID subscriptionId, UUID projectId) {
}
