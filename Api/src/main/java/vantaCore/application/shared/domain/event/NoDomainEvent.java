package vantaCore.application.shared.domain.event;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Explicit opt-out from the "nothing happens without a domain event" rule (see
 * RequireDomainEventMiddleware) for a command/query that changes no business state worth
 * publishing - e.g. sending a test webhook. reason is required so the exception is reviewable.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface NoDomainEvent {
    String reason();
}
