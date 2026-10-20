package vantaCore.application.release.domain.event;

import vantaCore.application.release.domain.ReleaseSnapshot;

import java.util.List;

/** An edit of an existing release that changed something (see ReleaseAggregate.changedSince) -
 including tickets added to / removed from it. */
public record ReleaseWasChanged(ReleaseSnapshot release, ReleaseSnapshot previous, List<String> changedFields) {

    public ReleaseWasChanged {
        changedFields = List.copyOf(changedFields);
    }
}
