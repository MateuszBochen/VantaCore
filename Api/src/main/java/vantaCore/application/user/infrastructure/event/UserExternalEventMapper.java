package vantaCore.application.user.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.user.domain.event.UserPasswordWasChanged;
import vantaCore.application.user.domain.event.UserRolesWereChanged;
import vantaCore.application.user.domain.event.UserWasChanged;
import vantaCore.application.user.domain.event.UserWasCreated;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Users aren't project-scoped (aggregate.projectId is null). Payloads carry profile data and role
 ids only - the domain events themselves never hold a password, hash or token. */
@Component
public class UserExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(UserWasCreated.class, "user.created",
                event -> aggregate(event.userId()),
                event -> {
                    Map<String, Object> snapshot = profile(event.userId(), event.email(), event.firstName(), event.lastName());
                    snapshot.put("roleIds", event.roleIds());
                    return new EventPayload(null, null, snapshot, Map.of("admin", event.admin()));
                }),
            ExternalEventMapping.of(UserWasChanged.class, "user.changed",
                event -> aggregate(event.userId()),
                event -> new EventPayload(
                    event.changedFields(),
                    null,
                    profile(event.userId(), event.email(), event.firstName(), event.lastName()),
                    null
                )),
            ExternalEventMapping.of(UserRolesWereChanged.class, "user.roles-changed",
                event -> aggregate(event.userId()),
                event -> new EventPayload(
                    List.of("roleIds"),
                    Map.of("roleIds", event.previousRoleIds()),
                    Map.of("id", event.userId(), "roleIds", event.roleIds()),
                    null
                )),
            ExternalEventMapping.of(UserPasswordWasChanged.class, "user.password-changed",
                event -> aggregate(event.userId()),
                event -> EventPayload.ofData(Map.of()))
        );
    }

    private static EventAggregate aggregate(UUID userId) {
        return new EventAggregate("user", userId, null);
    }

    private static Map<String, Object> profile(UUID userId, String email, String firstName, String lastName) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", userId);
        snapshot.put("email", email);
        snapshot.put("firstName", firstName);
        snapshot.put("lastName", lastName);
        return snapshot;
    }
}
