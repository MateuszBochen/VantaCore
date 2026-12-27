package vantaCore.application.release.appliaction.command.assignTicketToReleaseVersion;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.release.domain.event.TicketWasAssignedToRelease;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.release.domain.ReleaseAggregate;
import vantaCore.application.release.domain.ReleaseSnapshot;
import vantaCore.application.release.domain.repository.ReleaseAggregateRepositoryInterface;
import vantaCore.application.release.domain.vo.ReleaseStatus;
import vantaCore.application.shared.application.command.CommandHandlerInterface;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;

/** Adds a ticket to the project's "next" release - the PLAN-status release with the earliest
 plannedReleaseDate, resolved fresh at execution time (see the Automation Engine ADR: "next"
 changes as releases actually ship, so this isn't something a rule can cache). A no-op, not an
 error, if the project has no PLAN release at all. */
@Component
final public class AssignTicketToReleaseVersionCommandHandler implements CommandHandlerInterface<AssignTicketToReleaseVersionCommand> {

    private final ReleaseAggregateRepositoryInterface repository;
    private final EventBusInterface eventBus;

    public AssignTicketToReleaseVersionCommandHandler(
        ReleaseAggregateRepositoryInterface repository,
        EventBusInterface eventBus
    ) {
        this.repository = repository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(AssignTicketToReleaseVersionCommand command) {
        Optional<ReleaseSnapshot> nextRelease = this.repository.findAllByProjectId(command.getProjectId()).stream()
            .map(ReleaseAggregate::toSnapshot)
            .filter(release -> release.status() == ReleaseStatus.PLAN)
            .min(Comparator.comparing(ReleaseSnapshot::plannedReleaseDate, Comparator.nullsLast(LocalDate::compareTo)));

        if (nextRelease.isEmpty()) {
            DomainEventRecorder.nothingChanged();
            return null;
        }

        if (nextRelease.get().ticketIds().contains(command.getTicketId())) {
            DomainEventRecorder.nothingChanged();
            return null;
        }

        this.repository.addTicket(nextRelease.get().id(), command.getTicketId());

        this.eventBus.dispatch(new TicketWasAssignedToRelease(
            nextRelease.get().id().value(), command.getProjectId(), command.getTicketId()
        ));

        return null;
    }
}
