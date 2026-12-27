package vantaCore.application.importExport.domain.event;

import java.util.UUID;

/** Per-row details stay in the job report (API) - only the totals here. */
public record ImportWasFinished(
    UUID jobId,
    UUID projectId,
    int createdCount,
    int skippedCount,
    int failedCount,
    int skippedAttachmentsCount,
    int skippedCommentsCount
) {
}
