package vantaCore.application.board.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.board.domain.BoardSnapshot;
import vantaCore.application.board.domain.event.BoardWasChanged;
import vantaCore.application.board.domain.event.BoardWasCreated;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A board can span several projects - aggregate.projectId is null, the projects are in the
 snapshot's projectIds. */
@Component
public class BoardExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(BoardWasCreated.class, "board.created",
                event -> aggregate(event.board()),
                event -> EventPayload.ofSnapshot(snapshot(event.board()))),
            ExternalEventMapping.of(BoardWasChanged.class, "board.changed",
                event -> aggregate(event.board()),
                event -> {
                    Map<String, Object> previous = snapshot(event.previous());
                    Map<String, Object> before = new LinkedHashMap<>();
                    event.changedFields().forEach(field -> before.put(field, previous.get(field)));
                    return new EventPayload(event.changedFields(), before, snapshot(event.board()), null);
                })
        );
    }

    private static EventAggregate aggregate(BoardSnapshot board) {
        return new EventAggregate("board", board.id().value(), null);
    }

    private static Map<String, Object> snapshot(BoardSnapshot board) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", board.id().value());
        snapshot.put("name", board.name());
        snapshot.put("projectIds", board.projectIds());
        snapshot.put("columns", board.columns().stream()
            .map(column -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", column.id());
                item.put("name", column.name());
                item.put("color", column.color());
                item.put("statusIds", column.statusIds());
                return item;
            })
            .toList());
        snapshot.put("allowEditTicketInActiveSprint", board.allowEditTicketInActiveSprint());
        snapshot.put("allowChangeEstimateInActiveSprint", board.allowChangeEstimateInActiveSprint());
        snapshot.put("allowAddTicketToActiveSprint", board.allowAddTicketToActiveSprint());
        snapshot.put("allowRemoveTicketFromActiveSprint", board.allowRemoveTicketFromActiveSprint());
        return snapshot;
    }
}
