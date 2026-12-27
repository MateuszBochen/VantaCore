package vantaCore.application.ticket.domain.event;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A derived value was propagated up a ticket's ancestor chain - one event for the whole chain, not
 one per ancestor. rollup: "estimateAll", "timeSpent" (own + all ancestors' timeSpentAll) or
 "progress". delta: the added amount for estimateAll/timeSpent, null for progress.
 progressByTicketId: the new progress per recalculated ticket (null value = back to leaf semantics),
 empty for the other rollups. */
public record TicketRollupWasRecalculated(
    UUID projectId,
    UUID sourceTicketId,
    String rollup,
    List<UUID> affectedTicketIds,
    Double delta,
    Map<UUID, Integer> progressByTicketId
) {

    public TicketRollupWasRecalculated {
        affectedTicketIds = List.copyOf(affectedTicketIds);
        // LinkedHashMap rather than Map.copyOf - a null progress is meaningful here.
        progressByTicketId = Collections.unmodifiableMap(new LinkedHashMap<>(progressByTicketId));
    }
}
