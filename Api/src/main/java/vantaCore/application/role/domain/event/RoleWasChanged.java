package vantaCore.application.role.domain.event;

import java.util.Set;
import java.util.UUID;

/** Name and/or granted resources changed; previousResources lets consumers see what was revoked. */
public record RoleWasChanged(UUID roleId, String name, Set<String> resources, String previousName, Set<String> previousResources) {

    public RoleWasChanged {
        resources = Set.copyOf(resources);
        previousResources = Set.copyOf(previousResources);
    }
}
