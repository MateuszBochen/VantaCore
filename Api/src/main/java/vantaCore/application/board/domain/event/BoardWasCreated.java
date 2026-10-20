package vantaCore.application.board.domain.event;

import vantaCore.application.board.domain.BoardSnapshot;

public record BoardWasCreated(BoardSnapshot board) {
}
