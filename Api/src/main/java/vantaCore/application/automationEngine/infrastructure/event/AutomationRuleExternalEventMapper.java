package vantaCore.application.automationEngine.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.automationEngine.domain.AutomationEngineRuleSnapshot;
import vantaCore.application.automationEngine.domain.event.AutomationRuleWasDeleted;
import vantaCore.application.automationEngine.domain.event.AutomationRuleWasUpserted;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class AutomationRuleExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(AutomationRuleWasUpserted.class, "automation-rule.upserted",
                event -> new EventAggregate("automation-rule", event.rule().id().value(), event.rule().projectId()),
                event -> new EventPayload(null, null, snapshot(event.rule()), Map.of("created", event.created()))),
            ExternalEventMapping.of(AutomationRuleWasDeleted.class, "automation-rule.deleted",
                event -> new EventAggregate("automation-rule", event.ruleId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("name", event.name());
                    return EventPayload.ofData(data);
                })
        );
    }

    // Conditions/actions are plain records (type + params) - serialized as they are.
    private static Map<String, Object> snapshot(AutomationEngineRuleSnapshot rule) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", rule.id().value());
        snapshot.put("projectId", rule.projectId());
        snapshot.put("name", rule.name());
        snapshot.put("enabled", rule.enabled());
        snapshot.put("trigger", rule.trigger());
        snapshot.put("conditions", rule.conditions());
        snapshot.put("actions", rule.actions());
        snapshot.put("createdAt", rule.createdAt());
        snapshot.put("updatedAt", rule.updatedAt());
        return snapshot;
    }
}
