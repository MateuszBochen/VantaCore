package vantaCore.application.importExport.domain.event;

import java.util.UUID;

/** The job stopped before finishing; counts are what was done until then. errorType is the
 exception class only - the message may echo an external API's response (URLs, account details). */
public record ImportHasFailed(UUID jobId, UUID projectId, int createdCount, int failedCount, String errorType) {
}
