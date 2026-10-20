package vantaCore.application.user.domain.event;

import java.util.Set;
import java.util.UUID;

public record UserRolesWereChanged(UUID userId, Set<UUID> roleIds, Set<UUID> previousRoleIds) {

    public UserRolesWereChanged {
        roleIds = Set.copyOf(roleIds);
        previousRoleIds = Set.copyOf(previousRoleIds);
    }
}
