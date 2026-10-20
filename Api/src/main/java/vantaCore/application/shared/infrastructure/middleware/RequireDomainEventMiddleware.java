package vantaCore.application.shared.infrastructure.middleware;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vantaCore.application.messageBus.Envelope;
import vantaCore.application.messageBus.middleware.middlewareStack.MiddlewareStackInterface;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.shared.domain.bus.middleware.CommandMiddlewareInterface;
import vantaCore.application.shared.domain.bus.middleware.QueryMiddlewareInterface;
import vantaCore.application.shared.domain.event.NoDomainEvent;
import vantaCore.application.shared.domain.event.StateChanging;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Enforces "nothing happens without a domain event" (ADR-001): every command, and every query
 marked @StateChanging, must dispatch at least one domain event - itself or through the commands it
 dispatches. Opt out with @NoDomainEvent(reason).

 Log-only for now: a violation is logged once per message class and never fails the request, while
 the silent operations are being given events. A command that throws isn't checked - it changed
 nothing. */
@Service
public class RequireDomainEventMiddleware implements CommandMiddlewareInterface, QueryMiddlewareInterface {

    private static final Logger log = LoggerFactory.getLogger(RequireDomainEventMiddleware.class);

    private final Set<Class<?>> reported = ConcurrentHashMap.newKeySet();

    @Override
    public Envelope<Object, Object> handle(Envelope<Object, Object> envelope, MiddlewareStackInterface stack) throws Exception {
        Class<?> messageClass = envelope.getMessage().getClass();
        if (!mustRaiseEvent(messageClass)) {
            return stack.next(envelope);
        }

        DomainEventRecorder.Recorded<Envelope<Object, Object>> recorded = DomainEventRecorder.record(() -> stack.next(envelope));

        if (recorded.eventCount() == 0 && this.reported.add(messageClass)) {
            log.error(
                "{} changed state without dispatching any domain event - add one, or annotate it with @NoDomainEvent(reason = \"...\") (ADR-001)",
                messageClass.getName()
            );
        }

        return recorded.result();
    }

    // Commands always change state; queries only when they say so.
    private boolean mustRaiseEvent(Class<?> messageClass) {
        if (messageClass.isAnnotationPresent(NoDomainEvent.class)) {
            return false;
        }

        return messageClass.getSimpleName().endsWith("Command") || messageClass.isAnnotationPresent(StateChanging.class);
    }
}
