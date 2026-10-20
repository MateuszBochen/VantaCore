package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import vantaCore.application.messageBus.Envelope;
import vantaCore.application.messageBus.middleware.middlewareStack.MiddlewareStackInterface;
import vantaCore.application.shared.application.event.DomainEventRecorder;
import vantaCore.application.shared.domain.bus.middleware.EventMiddlewareInterface;

/** Counts every dispatched event towards the commands/queries currently being handled on this
 thread - see DomainEventRecorder / RequireDomainEventMiddleware. Independent of envelope building,
 which is skipped when no sink is registered. */
@Service
public class DomainEventRecordingMiddleware implements EventMiddlewareInterface {

    @Override
    public Envelope<Object, Object> handle(Envelope<Object, Object> envelope, MiddlewareStackInterface stack) throws Exception {
        DomainEventRecorder.recordEvent();

        return stack.next(envelope);
    }
}
