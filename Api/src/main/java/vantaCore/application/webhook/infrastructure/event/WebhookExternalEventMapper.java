package vantaCore.application.webhook.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.webhook.domain.event.WebhookSecretWasRegenerated;
import vantaCore.application.webhook.domain.event.WebhookSubscriptionWasChanged;
import vantaCore.application.webhook.domain.event.WebhookSubscriptionWasCreated;
import vantaCore.application.webhook.domain.event.WebhookSubscriptionWasDeleted;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Never the secret or the full target URL (for chat targets the URL is the credential). */
@Component
public class WebhookExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(WebhookSubscriptionWasCreated.class, "webhook-subscription.created",
                event -> aggregate(event.subscriptionId(), event.projectId()),
                event -> EventPayload.ofSnapshot(snapshot(
                    event.subscriptionId(), event.eventTypes(), event.targetType(), event.targetHost(), event.enabled()))),
            ExternalEventMapping.of(WebhookSubscriptionWasChanged.class, "webhook-subscription.changed",
                event -> aggregate(event.subscriptionId(), event.projectId()),
                event -> EventPayload.ofSnapshot(snapshot(
                    event.subscriptionId(), event.eventTypes(), event.targetType(), event.targetHost(), event.enabled()))),
            ExternalEventMapping.of(WebhookSubscriptionWasDeleted.class, "webhook-subscription.deleted",
                event -> aggregate(event.subscriptionId(), event.projectId()),
                event -> EventPayload.ofData(Map.of())),
            ExternalEventMapping.of(WebhookSecretWasRegenerated.class, "webhook-subscription.secret-regenerated",
                event -> aggregate(event.subscriptionId(), event.projectId()),
                event -> EventPayload.ofData(Map.of()))
        );
    }

    private static EventAggregate aggregate(UUID subscriptionId, UUID projectId) {
        return new EventAggregate("webhook-subscription", subscriptionId, projectId);
    }

    private static Map<String, Object> snapshot(UUID id, Set<String> eventTypes, String targetType, String targetHost, boolean enabled) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", id);
        snapshot.put("eventTypes", eventTypes);
        snapshot.put("targetType", targetType);
        snapshot.put("targetHost", targetHost);
        snapshot.put("enabled", enabled);
        return snapshot;
    }
}
