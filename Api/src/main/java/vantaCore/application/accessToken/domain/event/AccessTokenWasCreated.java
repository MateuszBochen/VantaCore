package vantaCore.application.accessToken.domain.event;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Never the token itself or its hash - tokenPrefix is only what lets a user tell tokens apart.
 scopes: resource codes the token is narrowed to (empty = everything its user can do). */
public record AccessTokenWasCreated(UUID tokenId, UUID userId, String name, String tokenPrefix, Set<String> scopes, Instant expiresAt) {

    public AccessTokenWasCreated {
        scopes = Set.copyOf(scopes);
    }
}
