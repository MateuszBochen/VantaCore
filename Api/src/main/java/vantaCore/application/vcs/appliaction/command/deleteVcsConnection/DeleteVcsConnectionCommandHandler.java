package vantaCore.application.vcs.appliaction.command.deleteVcsConnection;

import org.springframework.stereotype.Component;
import vantaCore.application.vcs.domain.event.VcsConnectionWasDeleted;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.shared.application.exception.VcsConnectionNotFoundException;
import vantaCore.application.vcs.domain.VcsConnectionSnapshot;
import vantaCore.application.vcs.domain.repository.VcsConnectionRepositoryInterface;
import vantaCore.application.vcs.domain.vo.VcsConnectionId;

@Component
final public class DeleteVcsConnectionCommandHandler implements CommandHandlerInterface<DeleteVcsConnectionCommand> {

    private final VcsConnectionRepositoryInterface repository;
    private final EventBusInterface eventBus;

    public DeleteVcsConnectionCommandHandler(VcsConnectionRepositoryInterface repository, EventBusInterface eventBus) {
        this.repository = repository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(DeleteVcsConnectionCommand command) {
        VcsConnectionId connectionId = new VcsConnectionId(command.getConnectionId());

        VcsConnectionSnapshot connection = this.repository.findById(connectionId).orElseThrow(VcsConnectionNotFoundException::new);

        if (!connection.projectId().equals(command.getProjectId())) {
            throw new VcsConnectionNotFoundException();
        }

        this.repository.deleteById(connectionId);

        this.eventBus.dispatch(new VcsConnectionWasDeleted(connectionId.value(), connection.projectId()));

        return null;
    }
}
