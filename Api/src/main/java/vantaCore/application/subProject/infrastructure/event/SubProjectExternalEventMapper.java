package vantaCore.application.subProject.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.subProject.domain.SubProjectAggregate;
import vantaCore.application.subProject.domain.event.SubProjectDocumentationWasUpdated;
import vantaCore.application.subProject.domain.event.SubProjectWasDeployed;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Deliberately no documentation content (scope, design, ADRs) - can be large; consumers that need
 it read the version through the API. */
@Component
public class SubProjectExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(SubProjectDocumentationWasUpdated.class, "sub-project.documentation-updated",
                event -> new EventAggregate(
                    "sub-project",
                    event.subProject().getSubProjectId().value(),
                    event.subProject().getProjectId().value()
                ),
                event -> EventPayload.ofSnapshot(snapshot(event.subProject()))),
            ExternalEventMapping.of(SubProjectWasDeployed.class, "sub-project.deployed",
                event -> new EventAggregate("sub-project", event.subProjectId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("versionId", event.versionId());
                    data.put("name", event.name());
                    return EventPayload.ofData(data);
                })
        );
    }

    private static Map<String, Object> snapshot(SubProjectAggregate subProject) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", subProject.getSubProjectId().value());
        snapshot.put("projectId", subProject.getProjectId().value());
        snapshot.put("versionId", subProject.getVersionId());
        snapshot.put("name", subProject.getName() != null ? subProject.getName().value() : null);
        snapshot.put("status", subProject.getStatus() != null ? subProject.getStatus().name() : null);
        snapshot.put("changedBy", subProject.getChangedBy() != null ? subProject.getChangedBy().value() : null);
        snapshot.put("changedAt", subProject.getChangedAt());
        return snapshot;
    }
}
