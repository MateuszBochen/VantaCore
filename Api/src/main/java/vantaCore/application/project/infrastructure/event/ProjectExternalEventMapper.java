package vantaCore.application.project.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.project.domain.event.ProjectStatusDoneFlagWasChanged;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.List;
import java.util.Map;

@Component
public class ProjectExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(ProjectStatusDoneFlagWasChanged.class, "project.status-done-flag-changed",
                event -> new EventAggregate("project", event.projectId(), event.projectId()),
                event -> EventPayload.ofData(Map.of(
                    "becameDoneStatusIds", event.becameDoneStatusIds(),
                    "becameNotDoneStatusIds", event.becameNotDoneStatusIds()
                )))
        );
    }
}
