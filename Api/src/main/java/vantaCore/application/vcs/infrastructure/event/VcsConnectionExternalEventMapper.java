package vantaCore.application.vcs.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.vcs.domain.event.VcsConnectionSecretWasRegenerated;
import vantaCore.application.vcs.domain.event.VcsConnectionWasCreated;
import vantaCore.application.vcs.domain.event.VcsConnectionWasDeleted;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Connection configuration only - never the webhook secret or webhook URL. (VCS activity on
 tickets - branches, commits, PRs - is mapped by VcsExternalEventMapper.) */
@Component
public class VcsConnectionExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(VcsConnectionWasCreated.class, "vcs-connection.created",
                event -> new EventAggregate("vcs-connection", event.connectionId(), event.projectId()),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("id", event.connectionId());
                    snapshot.put("provider", event.provider());
                    snapshot.put("repoUrl", event.repoUrl());
                    return EventPayload.ofSnapshot(snapshot);
                }),
            ExternalEventMapping.of(VcsConnectionWasDeleted.class, "vcs-connection.deleted",
                event -> new EventAggregate("vcs-connection", event.connectionId(), event.projectId()),
                event -> EventPayload.ofData(Map.of())),
            ExternalEventMapping.of(VcsConnectionSecretWasRegenerated.class, "vcs-connection.secret-regenerated",
                event -> new EventAggregate("vcs-connection", event.connectionId(), event.projectId()),
                event -> EventPayload.ofData(Map.of()))
        );
    }
}
