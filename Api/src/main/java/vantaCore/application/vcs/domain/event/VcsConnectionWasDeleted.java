package vantaCore.application.vcs.domain.event;

import java.util.UUID;

public record VcsConnectionWasDeleted(UUID connectionId, UUID projectId) {
}
