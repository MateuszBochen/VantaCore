package vantaCore.application.notification.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.notification.domain.event.NotificationPreferenceWasChanged;
import vantaCore.application.notification.domain.event.NotificationWasCreated;
import vantaCore.application.notification.domain.event.NotificationWasMarkedAsRead;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Notification payloads (ticket titles etc.) stay out - the type says what it was about. A
 preference has no id of its own in the contract; it's identified by (userId, projectId, eventType),
 so the aggregate id is derived from that key. */
@Component
public class NotificationExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(NotificationWasCreated.class, "notification.created",
                event -> new EventAggregate("notification", event.notificationId(), event.projectId()),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("id", event.notificationId());
                    snapshot.put("userId", event.userId());
                    snapshot.put("type", event.type());
                    snapshot.put("digest", event.digest());
                    return EventPayload.ofSnapshot(snapshot);
                }),
            ExternalEventMapping.of(NotificationWasMarkedAsRead.class, "notification.read",
                event -> new EventAggregate("notification", event.notificationId(), null),
                event -> EventPayload.ofData(Map.of("userId", event.userId()))),
            ExternalEventMapping.of(NotificationPreferenceWasChanged.class, "notification-preference.changed",
                event -> new EventAggregate(
                    "notification-preference",
                    UUID.nameUUIDFromBytes((event.userId() + ":" + event.projectId() + ":" + event.eventType()).getBytes()),
                    event.projectId()
                ),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("userId", event.userId());
                    snapshot.put("projectId", event.projectId());
                    snapshot.put("eventType", event.eventType());
                    snapshot.put("mode", event.mode());
                    return EventPayload.ofSnapshot(snapshot);
                })
        );
    }
}
