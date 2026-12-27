package vantaCore.application.ticket.appliaction.command.propagateEstimate;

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

/** Applies an estimate delta to this ticket's own estimate_all and every ancestor's, up to the root
 (unlike time_spent, there's no separate "own value" increment here - estimate itself is a normal
 mapped field already updated by the regular ticket save, only the rollup needs propagating). */
@Component
final public class PropagateEstimateCommandHandler implements CommandHandlerInterface<PropagateEstimateCommand> {

    private final TicketAggregateRepositoryInterface repository;
    private final EventBusInterface eventBus;

    public PropagateEstimateCommandHandler(TicketAggregateRepositoryInterface repository, EventBusInterface eventBus) {
        this.repository = repository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(PropagateEstimateCommand command) {
        double deltaEstimate = command.getDeltaEstimate();

        if (deltaEstimate == 0.0) {
            DomainEventRecorder.nothingChanged();
            return null;
        }

        UUID currentId = command.getTicketId();
        UUID projectId = null;
        List<UUID> affected = new ArrayList<>();

        while (currentId != null) {
            TicketId current = new TicketId(currentId);
            this.repository.incrementEstimateAll(current, deltaEstimate);
            affected.add(currentId);

            Optional<TicketSnapshot> snapshot = this.repository.findById(current).map(TicketAggregate::toSnapshot);
            if (projectId == null) {
                projectId = snapshot.map(TicketSnapshot::projectId).orElse(null);
            }
            currentId = snapshot.map(TicketSnapshot::parentId).orElse(null);
        }

        this.eventBus.dispatch(new TicketRollupWasRecalculated(
            projectId, command.getTicketId(), "estimateAll", affected, deltaEstimate, Map.of()
        ));

        return null;
    }
}
