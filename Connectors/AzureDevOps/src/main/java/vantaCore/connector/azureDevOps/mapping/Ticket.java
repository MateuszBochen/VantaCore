package vantaCore.connector.azureDevOps.mapping;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.UUID;

/** payload.snapshot of a ticket.* event - only what is mirrored as a plain field (see Api/docs/events.md). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Ticket(UUID id, String key, UUID projectId, UUID issueTypeId, UUID statusId, String title, String description, Integer priority, double estimate) {
}
