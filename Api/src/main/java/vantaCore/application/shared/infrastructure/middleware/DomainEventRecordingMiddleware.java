package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import vantaCore.application.shared.application.event.DomainEventRecorder;

/** Counts every dispatched event towards the commands/queries currently being handled on this
 thread - see DomainEventRecorder / RequireDomainEventMiddleware. Independent of envelope building,
 which is skipped when no sink is registered. */
@Service
public class DomainEventRecordingMiddleware implements Middleware {

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {
        DomainEventRecorder.recordEvent();

        return stack.next().handle(envelope, stack);
    }
}
