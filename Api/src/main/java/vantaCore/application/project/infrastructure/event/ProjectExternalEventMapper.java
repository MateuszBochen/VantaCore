package vantaCore.application.project.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.project.domain.ProjectAggregate;
import vantaCore.application.project.domain.event.ProjectSettingsWereChanged;
import vantaCore.application.project.domain.event.ProjectStatusDoneFlagWasChanged;
import vantaCore.application.project.domain.event.ProjectWasCreated;
import vantaCore.application.project.domain.vo.IssueType;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class ProjectExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(ProjectWasCreated.class, "project.created",
                event -> aggregate(event.project()),
                event -> EventPayload.ofSnapshot(snapshot(event.project()))),
            ExternalEventMapping.of(ProjectSettingsWereChanged.class, "project.settings-changed",
                event -> aggregate(event.project()),
                event -> {
                    Map<String, Object> previous = snapshot(event.previous());
                    Map<String, Object> before = new LinkedHashMap<>();
                    event.changedSections().forEach(section -> before.put(section, previous.get(section)));
                    return new EventPayload(event.changedSections(), before, snapshot(event.project()), null);
                }),
            ExternalEventMapping.of(ProjectStatusDoneFlagWasChanged.class, "project.status-done-flag-changed",
                event -> new EventAggregate("project", event.projectId(), event.projectId()),
                event -> EventPayload.ofData(Map.of(
                    "becameDoneStatusIds", event.becameDoneStatusIds(),
                    "becameNotDoneStatusIds", event.becameNotDoneStatusIds()
                )))
        );
    }

    private static EventAggregate aggregate(ProjectAggregate project) {
        return new EventAggregate("project", project.getId().value(), project.getId().value());
    }

    /** Public contract of a project's settings - plain values only. Keys of the top-level sections
     match ProjectAggregate.changedSettingsSince's section names. */
    private static Map<String, Object> snapshot(ProjectAggregate project) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", project.getId().value());
        snapshot.put("name", project.getName() != null ? project.getName().value() : null);
        snapshot.put("prefix", project.getPrefix() != null ? project.getPrefix().value() : null);
        snapshot.put("startingNumber", project.getStartingNumber() != null ? project.getStartingNumber().value() : null);
        snapshot.put("estimateUnit", project.getEstimateUnit());
        snapshot.put("statuses", project.getStatuses().stream()
            .map(status -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", status.id());
                item.put("name", status.name());
                item.put("color", status.color());
                item.put("isDone", status.isDone());
                return item;
            })
            .toList());
        snapshot.put("issueTypes", project.getIssueTypes().stream().map(ProjectExternalEventMapper::issueType).toList());
        snapshot.put("automationRules", project.getAutomationRules().stream()
            .map(rule -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", rule.id());
                item.put("parentTypeId", rule.parentTypeId());
                item.put("setParentStatusId", rule.setParentStatusId());
                return item;
            })
            .toList());
        snapshot.put("flags", project.getFlags().stream()
            .map(flag -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", flag.id());
                item.put("name", flag.name());
                item.put("color", flag.color());
                return item;
            })
            .toList());
        snapshot.put("customFieldDefinitions", project.getCustomFieldDefinitions().stream()
            .map(field -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", field.id());
                item.put("name", field.name());
                item.put("type", field.type() != null ? field.type().name() : null);
                item.put("options", field.options());
                item.put("multiple", field.multiple());
                return item;
            })
            .toList());
        return snapshot;
    }

    // Title/description templates are UI defaults, not configuration a consumer maps against - left out.
    private static Map<String, Object> issueType(IssueType issueType) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", issueType.id());
        item.put("name", issueType.name());
        item.put("color", issueType.color());
        item.put("estimable", issueType.estimable());
        item.put("initialStatusId", issueType.initialStatusId());
        item.put("childTypeIds", issueType.childTypeIds());
        item.put("workflow", issueType.workflow().stream()
            .map(step -> Map.of("statusId", step.statusId(), "allowedTransitionIds", step.allowedTransitionIds()))
            .toList());
        return item;
    }
}
