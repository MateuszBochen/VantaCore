package vantaCore.application.release.domain.event;

import java.util.UUID;

/** A ticket was put into the project's next planned release (automation action) - not dispatched
 when there was no planned release or the ticket was already in it. */
public record TicketWasAssignedToRelease(UUID releaseId, UUID projectId, UUID ticketId) {
}
