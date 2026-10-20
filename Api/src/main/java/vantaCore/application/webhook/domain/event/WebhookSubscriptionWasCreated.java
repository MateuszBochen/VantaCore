package vantaCore.application.webhook.domain.event;

import java.util.Set;
import java.util.UUID;

/** Never the secret, and only the target's host - for Slack/Teams/Discord the incoming-webhook URL
 itself is the credential. */
public record WebhookSubscriptionWasCreated(
    UUID subscriptionId, UUID projectId, Set<String> eventTypes, String targetType, String targetHost, boolean enabled
) {

    public WebhookSubscriptionWasCreated {
        eventTypes = Set.copyOf(eventTypes);
    }
}
