package vantaCore.application.shared.application.event.envelope;

import java.util.List;
import java.util.Map;

/** snapshot: the aggregate's state after the change (event-carried state transfer - consumers don't
 have to call back to the API per event). changedFields/before: only where the domain event itself
 knows what changed. data: event-specific facts that aren't part of the aggregate's state (who was
 mentioned, minutes logged, branch name, ...).

 Never put secrets here (password hashes, tokens, client/webhook secrets) - the payload leaves the
 process. */
public record EventPayload(
    List<String> changedFields,
    Map<String, Object> before,
    Map<String, Object> snapshot,
    Map<String, Object> data
) {

    public EventPayload {
        changedFields = changedFields == null ? List.of() : List.copyOf(changedFields);
        before = before == null ? Map.of() : before;
        data = data == null ? Map.of() : data;
    }

    public static EventPayload ofSnapshot(Map<String, Object> snapshot) {
        return new EventPayload(null, null, snapshot, null);
    }

    public static EventPayload ofData(Map<String, Object> data) {
        return new EventPayload(null, null, null, data);
    }
}
