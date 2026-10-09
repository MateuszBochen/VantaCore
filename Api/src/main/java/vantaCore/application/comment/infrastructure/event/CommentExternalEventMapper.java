package vantaCore.application.comment.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.comment.domain.CommentSnapshot;
import vantaCore.application.comment.domain.event.CommentWasAdded;
import vantaCore.application.comment.domain.event.CommentWasChanged;
import vantaCore.application.comment.domain.event.CommentWasDeleted;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.ticket.domain.repository.TicketAggregateRepositoryInterface;
import vantaCore.application.ticket.domain.vo.TicketId;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** CommentWasChanged/CommentWasDeleted don't carry the project - looked up from the ticket (a
 read-only cross-module lookup), since consumers route by aggregate.projectId. */
@Component
public class CommentExternalEventMapper implements ExternalEventMapperInterface {

    private final TicketAggregateRepositoryInterface ticketRepository;

    public CommentExternalEventMapper(TicketAggregateRepositoryInterface ticketRepository) {
        this.ticketRepository = ticketRepository;
    }

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(CommentWasAdded.class, "comment.added",
                event -> new EventAggregate("comment", event.comment().id().value(), event.ticket().projectId()),
                event -> EventPayload.ofSnapshot(snapshot(event.comment()))),
            ExternalEventMapping.of(CommentWasChanged.class, "comment.changed",
                event -> new EventAggregate("comment", event.comment().id().value(), projectIdOf(event.comment().ticketId())),
                event -> EventPayload.ofSnapshot(snapshot(event.comment()))),
            ExternalEventMapping.of(CommentWasDeleted.class, "comment.deleted",
                event -> new EventAggregate("comment", event.commentId(), projectIdOf(event.ticketId())),
                event -> EventPayload.ofData(Map.of("ticketId", event.ticketId())))
        );
    }

    private UUID projectIdOf(UUID ticketId) {
        return this.ticketRepository.findById(new TicketId(ticketId))
            .map(ticket -> ticket.toSnapshot().projectId())
            .orElse(null);
    }

    private static Map<String, Object> snapshot(CommentSnapshot comment) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", comment.id().value());
        snapshot.put("ticketId", comment.ticketId());
        snapshot.put("authorId", comment.authorId());
        snapshot.put("body", comment.body());
        snapshot.put("createdAt", comment.createdAt());
        snapshot.put("changedAt", comment.changedAt());
        return snapshot;
    }
}
