package vantaCore.application.notification.domain.event;

import java.util.UUID;

/** Not raised for a MUTED preference (nothing is stored then). digest: queued for the digest
 instead of pushed in real time. */
public record NotificationWasCreated(UUID notificationId, UUID userId, UUID projectId, String type, boolean digest) {
}
