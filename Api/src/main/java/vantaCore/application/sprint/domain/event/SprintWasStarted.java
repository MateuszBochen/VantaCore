package vantaCore.application.sprint.domain.event;

import vantaCore.application.sprint.domain.SprintSnapshot;

public record SprintWasStarted(SprintSnapshot sprint) {
}
