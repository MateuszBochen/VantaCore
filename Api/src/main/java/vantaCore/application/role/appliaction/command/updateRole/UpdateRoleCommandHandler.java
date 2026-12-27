package vantaCore.application.role.appliaction.command.updateRole;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.shared.domain.accessControl.Resource;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.role.domain.event.RoleWasChanged;
import vantaCore.application.role.appliaction.dto.RoleRequest;
import vantaCore.application.role.domain.RoleAggregate;
import vantaCore.application.role.domain.policy.NonSystemRolePolicy;
import vantaCore.application.role.domain.repository.RoleAggregateRepositoryInterface;
import vantaCore.application.role.domain.vo.RoleId;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.shared.application.dto.Notification;
import vantaCore.application.shared.application.exception.RoleNotFoundException;
import vantaCore.application.shared.application.exception.UnprocessableEntityException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
final public class UpdateRoleCommandHandler implements CommandHandlerInterface<UpdateRoleCommand> {

    private final RoleAggregateRepositoryInterface repository;
    private final NonSystemRolePolicy nonSystemRolePolicy;
    private final EventBusInterface eventBus;

    public UpdateRoleCommandHandler(
        RoleAggregateRepositoryInterface repository,
        NonSystemRolePolicy nonSystemRolePolicy,
        EventBusInterface eventBus
    ) {
        this.repository = repository;
        this.nonSystemRolePolicy = nonSystemRolePolicy;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(UpdateRoleCommand command) {
        RoleRequest request = command.getRoleRequest();
        RoleId id = new RoleId(command.getRoleId());

        RoleAggregate existing = this.repository.findById(id).orElseThrow(RoleNotFoundException::new);
        this.nonSystemRolePolicy.check(existing).assertAllowed();

        Optional<RoleAggregate> sameName = this.repository.findByName(request.getName());
        if (sameName.isPresent() && !sameName.get().getId().equals(id)) {
            throw new UnprocessableEntityException(List.of(new Notification(
                "role-name-exists",
                "A role with this name already exists",
                true
            )));
        }

        RoleAggregate role = existing.changeRole(request.getName(), request.getResources());
        this.repository.save(role);

        if (!Objects.equals(role.getName(), existing.getName()) || !role.getResources().equals(existing.getResources())) {
            this.eventBus.dispatch(new RoleWasChanged(
                role.getId().value(),
                role.getName(),
                codes(role.getResources()),
                existing.getName(),
                codes(existing.getResources())
            ));
        } else {
            DomainEventRecorder.nothingChanged();
        }

        return null;
    }

    private static Set<String> codes(Set<Resource> resources) {
        return resources.stream().map(Resource::getCode).collect(Collectors.toSet());
    }
}
