package vantaCore.application.sprint.domain.event;

import vantaCore.application.sprint.domain.SprintSnapshot;

/** An active sprint's actual (done) estimate was recomputed after its tickets changed - a system
 reaction, not a user edit. */
public record SprintEstimateWasRecalculated(SprintSnapshot sprint) {
}
