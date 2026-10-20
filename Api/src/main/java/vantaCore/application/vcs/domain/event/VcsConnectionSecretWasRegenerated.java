package vantaCore.application.vcs.domain.event;

import java.util.UUID;

/** Only that it happened - never the new secret. */
public record VcsConnectionSecretWasRegenerated(UUID connectionId, UUID projectId) {
}
