package vantaCore.application.ticket.domain.event;

import java.util.Set;
import java.util.UUID;

/** A status' isDone flag changed in project settings, so tickets sitting in it became done/not done
 without being edited - their doneAt was set/cleared in bulk. */
public record TicketsDoneAtWereSynced(UUID projectId, Set<UUID> becameDoneTicketIds, Set<UUID> becameNotDoneTicketIds) {

    public TicketsDoneAtWereSynced {
        becameDoneTicketIds = Set.copyOf(becameDoneTicketIds);
        becameNotDoneTicketIds = Set.copyOf(becameNotDoneTicketIds);
    }
}
