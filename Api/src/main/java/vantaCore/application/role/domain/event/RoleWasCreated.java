package vantaCore.application.role.domain.event;

import java.util.Set;
import java.util.UUID;

/** resources: the granted resource codes. */
public record RoleWasCreated(UUID roleId, String name, Set<String> resources) {

    public RoleWasCreated {
        resources = Set.copyOf(resources);
    }
}
