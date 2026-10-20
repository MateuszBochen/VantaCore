package vantaCore.application.role.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.role.domain.event.RoleWasChanged;
import vantaCore.application.role.domain.event.RoleWasCreated;
import vantaCore.application.role.domain.event.RoleWasDeleted;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Roles are global (aggregate.projectId is null). resources = granted resource codes. */
@Component
public class RoleExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(RoleWasCreated.class, "role.created",
                event -> aggregate(event.roleId()),
                event -> EventPayload.ofSnapshot(snapshot(event.roleId(), event.name(), event.resources()))),
            ExternalEventMapping.of(RoleWasChanged.class, "role.changed",
                event -> aggregate(event.roleId()),
                event -> {
                    List<String> changed = new ArrayList<>();
                    Map<String, Object> before = new LinkedHashMap<>();
                    if (!Objects.equals(event.name(), event.previousName())) {
                        changed.add("name");
                        before.put("name", event.previousName());
                    }
                    if (!event.resources().equals(event.previousResources())) {
                        changed.add("resources");
                        before.put("resources", event.previousResources());
                    }
                    return new EventPayload(changed, before, snapshot(event.roleId(), event.name(), event.resources()), null);
                }),
            ExternalEventMapping.of(RoleWasDeleted.class, "role.deleted",
                event -> aggregate(event.roleId()),
                event -> EventPayload.ofData(nullable("name", event.name())))
        );
    }

    private static EventAggregate aggregate(UUID roleId) {
        return new EventAggregate("role", roleId, null);
    }

    private static Map<String, Object> snapshot(UUID roleId, String name, Set<String> resources) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", roleId);
        snapshot.put("name", name);
        snapshot.put("resources", resources);
        return snapshot;
    }

    private static Map<String, Object> nullable(String key, Object value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }
}
