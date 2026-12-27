package vantaCore.application.importExport.domain.event;

import java.util.UUID;

public record ImportWasStarted(UUID jobId, UUID projectId, String provider) {
}
