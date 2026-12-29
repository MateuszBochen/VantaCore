package vantaCore.connector.azureDevOps.event;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.mateuszbochen.messenger.annotation.AsMessage;

import java.time.Instant;
import java.util.UUID;

/** The envelope of every event VantaCore publishes, see Api/docs/events.md.
 sequence: orders the events, a lower one is older */
@AsMessage(serializedTypeName = VantaCoreEvent.TYPE_NAME)
public record VantaCoreEvent(
    UUID eventId,
    String type,
    Instant occurredAt,
    Long sequence,
    Aggregate aggregate,
    Actor actor,
    Payload payload
) {
    static final String TYPE_NAME = "vantacore-event";

    /** projectId: null for what belongs to no project */
    public record Aggregate(String type, UUID id, UUID projectId) {
    }

    public record Actor(String type, UUID userId) {
    }

    /** The shape of both depends on the type of the event. */
    public record Payload(JsonNode snapshot, JsonNode data) {
    }
}
