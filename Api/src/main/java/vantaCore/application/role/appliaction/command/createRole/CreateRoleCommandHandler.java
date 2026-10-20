package vantaCore.application.role.appliaction.command.createRole;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.domain.accessControl.Resource;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.role.domain.event.RoleWasCreated;
import vantaCore.application.role.appliaction.dto.RoleRequest;
import vantaCore.application.role.domain.RoleAggregate;
import vantaCore.application.role.domain.policy.CreateRolePolicy;
import vantaCore.application.role.domain.repository.RoleAggregateRepositoryInterface;
import vantaCore.application.role.domain.vo.RoleId;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import java.util.Set;
import java.util.stream.Collectors;

@Component
final public class CreateRoleCommandHandler implements CommandHandlerInterface<CreateRoleCommand> {

    private final RoleAggregateRepositoryInterface repository;
    private final CreateRolePolicy createRolePolicy;
    private final EventBusInterface eventBus;

    public CreateRoleCommandHandler(
        RoleAggregateRepositoryInterface repository,
        CreateRolePolicy createRolePolicy,
        EventBusInterface eventBus
    ) {
        this.repository = repository;
        this.createRolePolicy = createRolePolicy;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(CreateRoleCommand command) {
        RoleRequest request = command.getRoleRequest();

        this.createRolePolicy.check(request.getName()).assertAllowed();

        RoleAggregate role = RoleAggregate.create(RoleId.create(), request.getName(), request.getResources());
        this.repository.save(role);

        this.eventBus.dispatch(new RoleWasCreated(role.getId().value(), role.getName(), codes(role.getResources())));

        return null;
    }

    private static Set<String> codes(Set<Resource> resources) {
        return resources.stream().map(Resource::getCode).collect(Collectors.toSet());
    }
}
