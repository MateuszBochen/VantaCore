package vantaCore.application.webhook.domain.event;

import java.util.Set;
import java.util.UUID;

/** Same secret-free shape as WebhookSubscriptionWasCreated. */
public record WebhookSubscriptionWasChanged(
    UUID subscriptionId, UUID projectId, Set<String> eventTypes, String targetType, String targetHost, boolean enabled
) {

    public WebhookSubscriptionWasChanged {
        eventTypes = Set.copyOf(eventTypes);
    }
}
