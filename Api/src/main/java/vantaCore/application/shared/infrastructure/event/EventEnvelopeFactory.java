package vantaCore.application.shared.infrastructure.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventCorrelationContext;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Builds the external EventEnvelope for a dispatched domain event from the mapping its module
 registered (ExternalEventMapperInterface). Must be called on the dispatching thread - actor and
 correlation are read from thread-bound context. */
@Component
public class EventEnvelopeFactory {

    private static final Logger log = LoggerFactory.getLogger(EventEnvelopeFactory.class);

    private final Map<Class<?>, ExternalEventMapping<?>> mappingsByEventClass = new HashMap<>();
    private final Set<Class<?>> reportedUnmapped = ConcurrentHashMap.newKeySet();
    private final EventActorResolver actorResolver;

    public EventEnvelopeFactory(List<ExternalEventMapperInterface> mappers, EventActorResolver actorResolver) {
        this.actorResolver = actorResolver;

        for (ExternalEventMapperInterface mapper : mappers) {
            for (ExternalEventMapping<?> mapping : mapper.mappings()) {
                ExternalEventMapping<?> existing = this.mappingsByEventClass.putIfAbsent(mapping.eventClass(), mapping);
                if (existing != null) {
                    throw new IllegalStateException("Duplicate external event mapping for " + mapping.eventClass().getName());
                }
            }
        }
    }

    /** Empty for an event class no module has mapped yet (logged once per class) or when its mapping
     fails (logged) - never thrown, so neither can break the operation that raised the event. */
    public Optional<EventEnvelope> build(Object event) {
        ExternalEventMapping<?> mapping = this.mappingsByEventClass.get(event.getClass());
        if (mapping == null) {
            if (this.reportedUnmapped.add(event.getClass())) {
                log.warn("No external event mapping for {} - it is not published outside the process", event.getClass().getName());
            }
            return Optional.empty();
        }

        try {
            return Optional.of(build(mapping, event));
        } catch (RuntimeException exception) {
            // Building the envelope is a side concern of dispatching the event - a mapping bug must
            // never fail the user operation that raised it.
            log.error("Could not build event envelope for {}", event.getClass().getName(), exception);
            return Optional.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private <E> EventEnvelope build(ExternalEventMapping<E> mapping, Object event) {
        E typedEvent = (E) event;

        return new EventEnvelope(
            UUID.randomUUID(),
            mapping.type(),
            mapping.version(),
            Instant.now(),
            null,
            mapping.aggregate().apply(typedEvent),
            this.actorResolver.resolve(),
            EventCorrelationContext.correlationId().orElseGet(UUID::randomUUID),
            EventCorrelationContext.causationId().orElse(null),
            mapping.payload().apply(typedEvent)
        );
    }
}
