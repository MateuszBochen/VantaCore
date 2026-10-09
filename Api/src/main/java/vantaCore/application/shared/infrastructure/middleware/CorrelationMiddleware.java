package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import vantaCore.application.messageBus.Envelope;
import vantaCore.application.messageBus.middleware.middlewareStack.MiddlewareStackInterface;
import vantaCore.application.shared.application.event.envelope.EventCorrelationContext;
import vantaCore.application.shared.domain.bus.middleware.CommandMiddlewareInterface;
import vantaCore.application.shared.domain.bus.middleware.QueryMiddlewareInterface;

import java.util.UUID;

/** Opens a new correlation for the outermost command/query on a thread; nested messages (a bulk
 update's per-ticket commands, commands dispatched from event handlers) see one already open and
 inherit it. See EventCorrelationContext. */
@Service
public class CorrelationMiddleware implements CommandMiddlewareInterface, QueryMiddlewareInterface {

    @Override
    public Envelope<Object, Object> handle(Envelope<Object, Object> envelope, MiddlewareStackInterface stack) throws Exception {
        if (EventCorrelationContext.correlationId().isPresent()) {
            return stack.next(envelope);
        }

        return EventCorrelationContext.call(UUID.randomUUID(), null, () -> stack.next(envelope));
    }
}
