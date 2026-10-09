package vantaCore.application.shared.application.event.envelope;

/** Who caused an event. Non-USER actors are recognized by a marker authority (see authority()) that
 the synthetic security contexts of background workers add to their own authentication -
 AutomationSecurityContext, ImportJobSecurityContext - so no handler has to pass it along. */
public enum ActorType {
    USER,
    SYSTEM,
    AUTOMATION,
    IMPORT,
    INTEGRATION;

    public String authority() {
        return "ACTOR_" + this.name();
    }
}
