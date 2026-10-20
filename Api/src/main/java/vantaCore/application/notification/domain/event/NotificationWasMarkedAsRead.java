package vantaCore.application.notification.domain.event;

import java.util.UUID;

public record NotificationWasMarkedAsRead(UUID notificationId, UUID userId) {
}
