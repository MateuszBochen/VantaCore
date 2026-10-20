package vantaCore.application.user.domain.event;

import java.util.Set;
import java.util.UUID;

/** Plain fields only, never the UserAggregate - it carries the password hash. admin: the bootstrap
 administrator created through the public admin endpoint. */
public record UserWasCreated(UUID userId, String email, String firstName, String lastName, Set<UUID> roleIds, boolean admin) {

    public UserWasCreated {
        roleIds = Set.copyOf(roleIds);
    }
}
