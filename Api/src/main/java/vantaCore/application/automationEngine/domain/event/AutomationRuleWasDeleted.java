package vantaCore.application.automationEngine.domain.event;

import java.util.UUID;

public record AutomationRuleWasDeleted(UUID ruleId, UUID projectId, String name) {
}
