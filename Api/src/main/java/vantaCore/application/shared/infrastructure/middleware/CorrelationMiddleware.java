package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import vantaCore.application.shared.application.event.envelope.EventCorrelationContext;

import java.util.UUID;

/** Opens a new correlation for the outermost command/query on a thread; nested messages (a bulk
 update's per-ticket commands, commands dispatched from event handlers) see one already open and
 inherit it. See EventCorrelationContext. */
@Service
public class CorrelationMiddleware implements Middleware {

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {
        if (EventCorrelationContext.correlationId().isPresent()) {
            return stack.next().handle(envelope, stack);
        }

        return EventCorrelationContext.call(UUID.randomUUID(), null, () -> stack.next().handle(envelope, stack));
    }
}
