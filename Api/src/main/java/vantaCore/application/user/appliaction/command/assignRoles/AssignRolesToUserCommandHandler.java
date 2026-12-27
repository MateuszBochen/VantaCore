package vantaCore.application.user.appliaction.command.assignRoles;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.user.domain.event.UserRolesWereChanged;
import vantaCore.application.role.domain.RoleAggregate;
import vantaCore.application.role.domain.repository.RoleAggregateRepositoryInterface;
import vantaCore.application.role.domain.vo.RoleId;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.shared.application.exception.RoleNotFoundException;
import vantaCore.application.user.appliaction.dto.AssignRolesToUserRequest;
import vantaCore.application.user.domain.UserAggregate;
import vantaCore.application.user.domain.repository.UserAggregateRepositoryInterface;
import vantaCore.application.user.domain.vo.UserId;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
final public class AssignRolesToUserCommandHandler implements CommandHandlerInterface<AssignRolesToUserCommand> {

    private final UserAggregateRepositoryInterface repository;
    private final RoleAggregateRepositoryInterface roleAggregateRepository;
    private final EventBusInterface eventBus;

    public AssignRolesToUserCommandHandler(
        UserAggregateRepositoryInterface repository,
        RoleAggregateRepositoryInterface roleAggregateRepository,
        EventBusInterface eventBus
    ) {
        this.repository = repository;
        this.roleAggregateRepository = roleAggregateRepository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(AssignRolesToUserCommand command) {
        AssignRolesToUserRequest request = command.getAssignRolesToUserRequest();
        UserAggregate existing = this.repository.findById(new UserId(command.getUserId()));

        Set<RoleId> roleIds = request.getRoleIds().stream().map(RoleId::new).collect(Collectors.toSet());
        List<RoleAggregate> foundRoles = this.roleAggregateRepository.findAllById(roleIds);
        if (foundRoles.size() != roleIds.size()) {
            throw new RoleNotFoundException();
        }

        UserAggregate user = new UserAggregate(
            existing.getId(),
            existing.getCredentials(),
            existing.getProfile(),
            roleIds
        );

        this.repository.save(user);

        if (!roleIds.equals(existing.getRoleIds())) {
            this.eventBus.dispatch(new UserRolesWereChanged(
                existing.getId().value(),
                roleIds.stream().map(RoleId::value).collect(Collectors.toSet()),
                existing.getRoleIds().stream().map(RoleId::value).collect(Collectors.toSet())
            ));
        } else {
            DomainEventRecorder.nothingChanged();
        }

        return null;
    }
}
