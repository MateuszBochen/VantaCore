package vantaCore.application.sprint.domain.event;

import vantaCore.application.sprint.domain.SprintSnapshot;

import java.util.List;

/** Planning change of an existing sprint - name, dates and/or its ticket set (both from a full
 sprint edit and from adding/removing single tickets). changedFields: see
 SprintAggregate.changedPlanningSince. Not dispatched for an edit that changed nothing. */
public record SprintWasChanged(SprintSnapshot sprint, SprintSnapshot previous, List<String> changedFields) {

    public SprintWasChanged {
        changedFields = List.copyOf(changedFields);
    }
}
