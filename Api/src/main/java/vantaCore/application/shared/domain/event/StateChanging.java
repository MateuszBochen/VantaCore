package vantaCore.application.shared.domain.event;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a query that changes state - a query only because it has to return data (a generated
 * token/secret, a per-item result) - so RequireDomainEventMiddleware holds it to the same rule as a
 * command: it must dispatch at least one domain event. Queries without this annotation are reads
 * and are not checked.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface StateChanging {
}
