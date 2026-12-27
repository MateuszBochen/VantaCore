package vantaCore.application.ticket.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.ticket.domain.TicketSnapshot;
import vantaCore.application.ticket.domain.event.NewTicketWasCreated;
import vantaCore.application.ticket.domain.event.TicketFieldWasChanged;
import vantaCore.application.ticket.domain.event.TicketRollupWasRecalculated;
import vantaCore.application.ticket.domain.event.TicketsDoneAtWereSynced;
import vantaCore.application.ticket.domain.event.TicketStatusWasChanged;
import vantaCore.application.ticket.domain.event.TicketWasChanged;
import vantaCore.application.ticket.domain.event.TicketWasDeleted;
import vantaCore.application.ticket.domain.event.UsersWereMentionedInTicket;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class TicketExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(NewTicketWasCreated.class, "ticket.created",
                event -> aggregate(event.ticket()),
                event -> EventPayload.ofSnapshot(snapshot(event.ticket()))),
            ExternalEventMapping.of(TicketWasChanged.class, "ticket.changed",
                event -> aggregate(event.ticket()),
                event -> EventPayload.ofSnapshot(snapshot(event.ticket()))),
            ExternalEventMapping.of(TicketStatusWasChanged.class, "ticket.status-changed",
                event -> aggregate(event.ticket()),
                event -> new EventPayload(
                    List.of("statusId"),
                    nullable("statusId", event.previousStatusId()),
                    snapshot(event.ticket()),
                    null
                )),
            ExternalEventMapping.of(TicketFieldWasChanged.class, "ticket.custom-field-changed",
                event -> aggregate(event.ticket()),
                event -> new EventPayload(
                    List.of("customFields." + event.fieldId()),
                    null,
                    snapshot(event.ticket()),
                    nullable("fieldId", event.fieldId())
                )),
            ExternalEventMapping.of(TicketWasDeleted.class, "ticket.deleted",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(nullable("key", event.ticketKey()))),
            ExternalEventMapping.of(UsersWereMentionedInTicket.class, "ticket.users-mentioned",
                event -> aggregate(event.ticket()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("mentionedUserIds", event.mentionedUserIds());
                    data.put("mentionedByUserId", event.mentionedByUserId());
                    return new EventPayload(null, null, snapshot(event.ticket()), data);
                }),
            ExternalEventMapping.of(TicketRollupWasRecalculated.class, "ticket.rollup-recalculated",
                event -> new EventAggregate("ticket", event.sourceTicketId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("rollup", event.rollup());
                    data.put("affectedTicketIds", event.affectedTicketIds());
                    data.put("delta", event.delta());
                    data.put("progressByTicketId", event.progressByTicketId());
                    return EventPayload.ofData(data);
                }),
            ExternalEventMapping.of(TicketsDoneAtWereSynced.class, "ticket.done-at-synced",
                event -> new EventAggregate("project", event.projectId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("becameDoneTicketIds", event.becameDoneTicketIds());
                    data.put("becameNotDoneTicketIds", event.becameNotDoneTicketIds());
                    return EventPayload.ofData(data);
                })
        );
    }

    private static EventAggregate aggregate(TicketSnapshot ticket) {
        return new EventAggregate("ticket", ticket.id().value(), ticket.projectId());
    }

    /** Public contract of a ticket's state - plain values only, no domain value objects. */
    private static Map<String, Object> snapshot(TicketSnapshot ticket) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", ticket.id().value());
        snapshot.put("key", ticket.key().value());
        snapshot.put("projectId", ticket.projectId());
        snapshot.put("subProjectId", ticket.subProjectId());
        snapshot.put("issueTypeId", ticket.issueTypeId());
        snapshot.put("statusId", ticket.statusId());
        snapshot.put("parentId", ticket.parentId());
        snapshot.put("authorId", ticket.authorId());
        snapshot.put("title", ticket.title());
        snapshot.put("description", ticket.description());
        snapshot.put("priority", ticket.priority());
        snapshot.put("estimate", ticket.estimate());
        snapshot.put("assigneeIds", ticket.assigneeIds());
        snapshot.put("flagIds", ticket.flagIds());
        snapshot.put("tags", ticket.tags());
        snapshot.put("customFields", ticket.customFields());
        snapshot.put("relatedTickets", ticket.relatedTickets().stream()
            .map(relation -> Map.of("ticketId", relation.relatedTicketId(), "type", relation.type().name()))
            .toList());
        snapshot.put("createdAt", ticket.createdAt());
        snapshot.put("changedAt", ticket.changedAt());
        snapshot.put("doneAt", ticket.doneAt());
        return snapshot;
    }

    // Map.of rejects null values, and a missing previous status/key is still worth sending as null.
    private static Map<String, Object> nullable(String key, Object value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }
}
