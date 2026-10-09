package vantaCore.application.shared.infrastructure.event;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.ActorType;
import vantaCore.application.shared.application.event.envelope.EventActor;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Reads who is behind the current thread's work from the SecurityContext: a background worker's
 marker authority (ActorType.authority()) wins, any other authenticated principal is a USER, and no
 authentication at all (scheduled jobs, public inbound webhooks) is SYSTEM. */
@Component
public class EventActorResolver {

    private static final Set<ActorType> MARKED_TYPES = Arrays.stream(ActorType.values())
        .filter(type -> type != ActorType.USER && type != ActorType.SYSTEM)
        .collect(Collectors.toUnmodifiableSet());

    public EventActor resolve() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return new EventActor(ActorType.SYSTEM, null);
        }

        Optional<UUID> userId = parseUserId(authentication.getName());
        if (userId.isEmpty()) {
            // e.g. Spring's "anonymousUser" on a permitAll endpoint
            return new EventActor(ActorType.SYSTEM, null);
        }

        Set<String> authorities = authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .collect(Collectors.toSet());

        ActorType type = MARKED_TYPES.stream()
            .filter(candidate -> authorities.contains(candidate.authority()))
            .findFirst()
            .orElse(ActorType.USER);

        return new EventActor(type, userId.get());
    }

    private Optional<UUID> parseUserId(String name) {
        try {
            return Optional.of(UUID.fromString(name));
        } catch (IllegalArgumentException | NullPointerException exception) {
            return Optional.empty();
        }
    }
}
