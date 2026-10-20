package vantaCore.application.board.domain.event;

import vantaCore.application.board.domain.BoardSnapshot;

import java.util.List;

/** An edit of an existing board that changed something (see BoardAggregate.changedSince). */
public record BoardWasChanged(BoardSnapshot board, BoardSnapshot previous, List<String> changedFields) {

    public BoardWasChanged {
        changedFields = List.copyOf(changedFields);
    }
}
