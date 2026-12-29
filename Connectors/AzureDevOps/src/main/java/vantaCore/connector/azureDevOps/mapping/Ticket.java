package vantaCore.connector.azureDevOps.mapping;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** What is mirrored of a ticket. The REST API and payload.snapshot of a ticket.* event use the same names.
 childCount: only from the REST API, 0 in an event */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Ticket(
    UUID id,
    String key,
    UUID projectId,
    UUID issueTypeId,
    UUID statusId,
    UUID parentId,
    String title,
    String description,
    Integer priority,
    double estimate,
    Set<UUID> assigneeIds,
    Instant changedAt,
    int childCount
) {
    public Ticket {
        assigneeIds = assigneeIds == null ? Set.of() : assigneeIds;
    }
}
