package vantaCore.application.sprint.domain.event;

import vantaCore.application.sprint.domain.SprintSnapshot;

/** The snapshot carries the closing report (per-ticket status/time at close) and the
 initial/closing/actual estimate totals. */
public record SprintWasClosed(SprintSnapshot sprint) {
}
