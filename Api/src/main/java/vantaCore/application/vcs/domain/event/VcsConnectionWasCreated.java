package vantaCore.application.vcs.domain.event;

import java.util.UUID;

/** Never the webhook secret (nor the webhook URL, which embeds it for some providers). */
public record VcsConnectionWasCreated(UUID connectionId, UUID projectId, String provider, String repoUrl) {
}
