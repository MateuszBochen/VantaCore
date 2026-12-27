package vantaCore.application.ticket.appliaction.command.propagateTimeSpent;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.ticket.domain.event.TicketRollupWasRecalculated;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.ticket.domain.TicketAggregate;
import vantaCore.application.ticket.domain.TicketSnapshot;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.ticket.domain.repository.TicketAggregateRepositoryInterface;
import vantaCore.application.ticket.domain.vo.TicketId;

import java.util.UUID;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Applies a worklog time delta to a ticket's own time_spent, and to time_spent_all on that ticket
 and every ancestor up to the root. */
@Component
final public class PropagateTimeSpentCommandHandler implements CommandHandlerInterface<PropagateTimeSpentCommand> {

    private final TicketAggregateRepositoryInterface repository;
    private final EventBusInterface eventBus;

    public PropagateTimeSpentCommandHandler(TicketAggregateRepositoryInterface repository, EventBusInterface eventBus) {
        this.repository = repository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(PropagateTimeSpentCommand command) {
        int deltaMinutes = command.getDeltaMinutes();

        if (deltaMinutes == 0) {
            DomainEventRecorder.nothingChanged();
            return null;
        }

        TicketId ticketId = new TicketId(command.getTicketId());
        this.repository.incrementTimeSpent(ticketId, deltaMinutes);

        UUID currentId = command.getTicketId();
        UUID projectId = null;
        List<UUID> affected = new ArrayList<>();

        while (currentId != null) {
            TicketId current = new TicketId(currentId);
            this.repository.incrementTimeSpentAll(current, deltaMinutes);
            affected.add(currentId);

            Optional<TicketSnapshot> snapshot = this.repository.findById(current).map(TicketAggregate::toSnapshot);
            if (projectId == null) {
                projectId = snapshot.map(TicketSnapshot::projectId).orElse(null);
            }
            currentId = snapshot.map(TicketSnapshot::parentId).orElse(null);
        }

        this.eventBus.dispatch(new TicketRollupWasRecalculated(
            projectId, command.getTicketId(), "timeSpent", affected, (double) deltaMinutes, Map.of()
        ));

        return null;
    }
}
