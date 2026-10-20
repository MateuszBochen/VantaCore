package vantaCore.application.webhook.domain.event;

import java.util.UUID;

public record WebhookSubscriptionWasDeleted(UUID subscriptionId, UUID projectId) {
}
