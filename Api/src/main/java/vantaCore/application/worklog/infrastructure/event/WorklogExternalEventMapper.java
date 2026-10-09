package vantaCore.application.worklog.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.ticket.domain.repository.TicketAggregateRepositoryInterface;
import vantaCore.application.ticket.domain.vo.TicketId;
import vantaCore.application.worklog.domain.WorklogEntrySnapshot;
import vantaCore.application.worklog.domain.event.TicketTimeWasLogged;
import vantaCore.application.worklog.domain.event.WorklogEntryWasChanged;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Worklog events don't carry the project - looked up from the ticket (read-only cross-module
 lookup), since consumers route by aggregate.projectId. */
@Component
public class WorklogExternalEventMapper implements ExternalEventMapperInterface {

    private final TicketAggregateRepositoryInterface ticketRepository;

    public WorklogExternalEventMapper(TicketAggregateRepositoryInterface ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(TicketTimeWasLogged.class, "worklog.time-logged",
                event -> new EventAggregate("ticket", event.ticketId(), projectIdOf(event.ticketId())),
                event -> EventPayload.ofData(Map.of("deltaMinutes", event.deltaMinutes()))),
            ExternalEventMapping.of(WorklogEntryWasChanged.class, "worklog.entry-changed",
                event -> new EventAggregate("worklog-entry", event.entry().id().value(), projectIdOf(event.entry().ticketId())),
                event -> EventPayload.ofSnapshot(snapshot(event.entry())))
        );
    }

    private UUID projectIdOf(UUID ticketId) {
        return this.ticketRepository.findById(new TicketId(ticketId))
            .map(ticket -> ticket.toSnapshot().projectId())
            .orElse(null);
    }

    private static Map<String, Object> snapshot(WorklogEntrySnapshot entry) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", entry.id().value());
        snapshot.put("ticketId", entry.ticketId());
        snapshot.put("userId", entry.userId());
        snapshot.put("minutes", entry.minutes());
        snapshot.put("date", entry.date());
        snapshot.put("note", entry.note());
        snapshot.put("createdAt", entry.createdAt());
        return snapshot;
    }
}
