package vantaCore.application.release.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.release.domain.ReleaseSnapshot;
import vantaCore.application.release.domain.event.ReleaseWasChanged;
import vantaCore.application.release.domain.event.ReleaseWasCreated;
import vantaCore.application.release.domain.event.TicketWasAssignedToRelease;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class ReleaseExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(ReleaseWasCreated.class, "release.created",
                event -> aggregate(event.release()),
                event -> EventPayload.ofSnapshot(snapshot(event.release()))),
            ExternalEventMapping.of(ReleaseWasChanged.class, "release.changed",
                event -> aggregate(event.release()),
                event -> {
                    Map<String, Object> previous = snapshot(event.previous());
                    Map<String, Object> before = new LinkedHashMap<>();
                    event.changedFields().forEach(field -> before.put(field, previous.get(field)));

                    Set<UUID> added = new HashSet<>(event.release().ticketIds());
                    added.removeAll(event.previous().ticketIds());
                    Set<UUID> removed = new HashSet<>(event.previous().ticketIds());
                    removed.removeAll(event.release().ticketIds());

                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("addedTicketIds", added);
                    data.put("removedTicketIds", removed);
                    return new EventPayload(event.changedFields(), before, snapshot(event.release()), data);
                }),
            ExternalEventMapping.of(TicketWasAssignedToRelease.class, "release.ticket-assigned",
                event -> new EventAggregate("release", event.releaseId(), event.projectId()),
                event -> EventPayload.ofData(Map.of("ticketId", event.ticketId())))
        );
    }

    private static EventAggregate aggregate(ReleaseSnapshot release) {
        return new EventAggregate("release", release.id().value(), release.projectId());
    }

    private static Map<String, Object> snapshot(ReleaseSnapshot release) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", release.id().value());
        snapshot.put("projectId", release.projectId());
        snapshot.put("versionNumber", release.versionNumber());
        snapshot.put("name", release.name());
        snapshot.put("status", release.status() != null ? release.status().name() : null);
        snapshot.put("plannedReleaseDate", release.plannedReleaseDate());
        snapshot.put("afterCarePeriod", release.afterCarePeriod());
        snapshot.put("ticketIds", release.ticketIds());
        return snapshot;
    }
}
