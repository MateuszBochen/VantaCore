package vantaCore.application.sprint.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.sprint.domain.SprintSnapshot;
import vantaCore.application.sprint.domain.event.SprintEstimateWasRecalculated;
import vantaCore.application.sprint.domain.event.SprintWasChanged;
import vantaCore.application.sprint.domain.event.SprintWasClosed;
import vantaCore.application.sprint.domain.event.SprintWasCreated;
import vantaCore.application.sprint.domain.event.SprintWasStarted;
import vantaCore.application.sprint.domain.vo.EstimateUnitValue;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** A sprint belongs to a board, which can span several projects - so aggregate.projectId is null
 and consumers filter by boardId (in the snapshot) or by the tickets' own events. */
@Component
public class SprintExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(SprintWasCreated.class, "sprint.created",
                event -> aggregate(event.sprint()),
                event -> EventPayload.ofSnapshot(snapshot(event.sprint()))),
            ExternalEventMapping.of(SprintWasChanged.class, "sprint.changed",
                event -> aggregate(event.sprint()),
                event -> {
                    Map<String, Object> previous = snapshot(event.previous());
                    Map<String, Object> before = new LinkedHashMap<>();
                    event.changedFields().forEach(field -> before.put(field, previous.get(field)));

                    Set<UUID> added = new HashSet<>(event.sprint().ticketIds());
                    added.removeAll(event.previous().ticketIds());
                    Set<UUID> removed = new HashSet<>(event.previous().ticketIds());
                    removed.removeAll(event.sprint().ticketIds());

                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("addedTicketIds", added);
                    data.put("removedTicketIds", removed);
                    return new EventPayload(event.changedFields(), before, snapshot(event.sprint()), data);
                }),
            ExternalEventMapping.of(SprintWasStarted.class, "sprint.started",
                event -> aggregate(event.sprint()),
                event -> EventPayload.ofSnapshot(snapshot(event.sprint()))),
            ExternalEventMapping.of(SprintWasClosed.class, "sprint.closed",
                event -> aggregate(event.sprint()),
                event -> EventPayload.ofSnapshot(snapshot(event.sprint()))),
            ExternalEventMapping.of(SprintEstimateWasRecalculated.class, "sprint.estimate-recalculated",
                event -> aggregate(event.sprint()),
                event -> EventPayload.ofSnapshot(snapshot(event.sprint())))
        );
    }

    private static EventAggregate aggregate(SprintSnapshot sprint) {
        return new EventAggregate("sprint", sprint.id().value(), null);
    }

    private static Map<String, Object> snapshot(SprintSnapshot sprint) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", sprint.id().value());
        snapshot.put("boardId", sprint.boardId());
        snapshot.put("name", sprint.name());
        snapshot.put("startDate", sprint.startDate());
        snapshot.put("endDate", sprint.endDate());
        snapshot.put("status", sprint.status() != null ? sprint.status().name() : null);
        snapshot.put("ticketIds", sprint.ticketIds());
        snapshot.put("startedAt", sprint.startedAt());
        snapshot.put("startedByUserId", sprint.startedByUserId());
        snapshot.put("closedAt", sprint.closedAt());
        snapshot.put("closedByUserId", sprint.closedByUserId());
        snapshot.put("report", sprint.report().stream()
            .map(entry -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("ticketId", entry.ticketId());
                item.put("statusId", entry.statusId());
                item.put("timeSpent", entry.timeSpent());
                return item;
            })
            .toList());
        snapshot.put("initialEstimate", estimates(sprint.initialEstimateUnit()));
        snapshot.put("closingEstimate", estimates(sprint.closingEstimateUnit()));
        snapshot.put("actualEstimate", estimates(sprint.actualEstimateUnit()));
        return snapshot;
    }

    private static List<Map<String, Object>> estimates(List<EstimateUnitValue> values) {
        return values.stream()
            .map(value -> Map.<String, Object>of("unit", value.unit(), "value", value.value()))
            .toList();
    }
}
