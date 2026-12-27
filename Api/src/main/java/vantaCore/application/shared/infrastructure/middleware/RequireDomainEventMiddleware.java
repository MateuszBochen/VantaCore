package vantaCore.application.shared.infrastructure.middleware;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import vantaCore.application.messageBus.Envelope;
import vantaCore.application.messageBus.middleware.middlewareStack.MiddlewareStackInterface;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.shared.domain.bus.middleware.CommandMiddlewareInterface;
import vantaCore.application.shared.domain.bus.middleware.QueryMiddlewareInterface;
import vantaCore.application.shared.domain.event.NoDomainEvent;
import vantaCore.application.shared.domain.event.StateChanging;

/** Enforces "nothing happens without a domain event" (ADR-001): every command, and every query
 marked @StateChanging, must dispatch at least one domain event - itself or through the commands it
 dispatches - unless it declared DomainEventRecorder.nothingChanged(). Opt a whole message class out
 with @NoDomainEvent(reason).

 app.events.require-domain-event: "strict" throws (dev profile - a developer notices immediately),
 anything else logs an error and lets the request succeed (never break production). A command that
 throws isn't checked - it changed nothing. */
@Service
public class RequireDomainEventMiddleware implements CommandMiddlewareInterface, QueryMiddlewareInterface {

    private static final Logger log = LoggerFactory.getLogger(RequireDomainEventMiddleware.class);

    private final boolean strict;

    public RequireDomainEventMiddleware(@Value("${app.events.require-domain-event:log}") String mode) {
        this.strict = "strict".equalsIgnoreCase(mode);
    }

    @Override
    public Envelope<Object, Object> handle(Envelope<Object, Object> envelope, MiddlewareStackInterface stack) throws Exception {
        Class<?> messageClass = envelope.getMessage().getClass();
        if (!mustRaiseEvent(messageClass)) {
            return stack.next(envelope);
        }

        DomainEventRecorder.Recorded<Envelope<Object, Object>> recorded = DomainEventRecorder.record(() -> stack.next(envelope));

        if (recorded.eventCount() == 0 && !recorded.nothingChanged()) {
            String message = messageClass.getName() + " changed state without dispatching any domain event - dispatch one, "
                + "call DomainEventRecorder.nothingChanged() when nothing changed, or annotate it with @NoDomainEvent(reason = \"...\") (ADR-001)";
            if (this.strict) {
                throw new IllegalStateException(message);
            }
            log.error(message);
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
