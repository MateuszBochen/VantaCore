package vantaCore.application.automationEngine.domain.event;

import vantaCore.application.automationEngine.domain.AutomationEngineRuleSnapshot;

/** created: true for a new rule, false for an edit (every save bumps updatedAt, so an edit always
 counts as a change). */
public record AutomationRuleWasUpserted(AutomationEngineRuleSnapshot rule, boolean created) {
}
