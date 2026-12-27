package vantaCore.application.ticket.appliaction.command.syncDoneAt;

import org.springframework.stereotype.Component;
import vantaCore.application.ticket.domain.event.TicketsDoneAtWereSynced;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.ticket.domain.repository.TicketAggregateRepositoryInterface;

/** Brings tickets' doneAt in line with a status whose isDone flag was flipped in project settings -
 see TicketAggregateRepositoryInterface.markDoneAtForStatuses for the rule. Doesn't touch changedAt
 or write ticket history: no ticket was edited, the project's definition of "done" was. */
@Component
final public class SyncDoneAtForStatusesCommandHandler implements CommandHandlerInterface<SyncDoneAtForStatusesCommand> {

    private final TicketAggregateRepositoryInterface repository;
    private final EventBusInterface eventBus;

    public SyncDoneAtForStatusesCommandHandler(TicketAggregateRepositoryInterface repository, EventBusInterface eventBus) {
        this.repository = repository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(SyncDoneAtForStatusesCommand command) {
        this.repository.markDoneAtForStatuses(command.getProjectId(), command.getBecameDoneStatusIds());
        this.repository.clearDoneAtForStatuses(command.getProjectId(), command.getBecameNotDoneStatusIds());

        this.eventBus.dispatch(new TicketsDoneAtWereSynced(
            command.getProjectId(),
            this.repository.findIdsByProjectIdAndStatusIds(command.getProjectId(), command.getBecameDoneStatusIds()),
            this.repository.findIdsByProjectIdAndStatusIds(command.getProjectId(), command.getBecameNotDoneStatusIds())
        ));

        return null;
    }
}
