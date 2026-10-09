package vantaCore.application.shared.application.event.envelope;

import java.util.function.Function;

/** How one domain event class maps onto the external contract. type is the routing key
 ("<aggregate>.<kebab-event>", e.g. "ticket.status-changed"); version is bumped on a breaking payload
 change. */
public record ExternalEventMapping<E>(
    Class<E> eventClass,
    String type,
    int version,
    Function<E, EventAggregate> aggregate,
    Function<E, EventPayload> payload
) {

    public static <E> ExternalEventMapping<E> of(
        Class<E> eventClass,
        String type,
        Function<E, EventAggregate> aggregate,
        Function<E, EventPayload> payload
    ) {
        return new ExternalEventMapping<>(eventClass, type, 1, aggregate, payload);
    }
}
