package vantaCore.application.notification.domain.event;

import java.util.UUID;

/** projectId null = all projects; eventType null = all event types. */
public record NotificationPreferenceWasChanged(UUID userId, UUID projectId, String eventType, String mode) {
}
