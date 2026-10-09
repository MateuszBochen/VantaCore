package vantaCore.application.documentation.platform.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.documentation.platform.domain.PlatformDocumentationAggregate;
import vantaCore.application.documentation.platform.domain.event.PlatformDocumentationWasUpdated;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Deliberately no document content - it can be hundreds of KB; consumers that need it read the
 version through the API. */
@Component
public class PlatformDocumentationExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(PlatformDocumentationWasUpdated.class, "documentation.platform-updated",
                event -> new EventAggregate(
                    "platform-documentation",
                    event.documentation().getProjectId().value(),
                    event.documentation().getProjectId().value()
                ),
                event -> EventPayload.ofSnapshot(snapshot(event.documentation())))
        );
    }

    private static Map<String, Object> snapshot(PlatformDocumentationAggregate documentation) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("projectId", documentation.getProjectId().value());
        snapshot.put("versionId", documentation.getVersionId());
        snapshot.put("changedBy", documentation.getChangedBy() != null ? documentation.getChangedBy().value() : null);
        snapshot.put("changedAt", documentation.getChangedAt());
        return snapshot;
    }
}
