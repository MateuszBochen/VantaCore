package vantaCore.application.shared.infrastructure.middleware;

import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import vantaCore.application.shared.application.event.AsyncEvent;

import java.util.concurrent.Executor;

/** Runs the handlers of an AsyncEvent on eventAsyncExecutor (after the current transaction commits),
 so dispatch() returns without waiting for them. Must stay the last middleware of event-bus: the ones
 before it need the dispatching thread. A failure has no request left to propagate to, so it's logged. */
@Service
public class AsyncEventMiddleware implements Middleware {

    private static final Logger log = LoggerFactory.getLogger(AsyncEventMiddleware.class);

    private final Executor asyncExecutor;

    public AsyncEventMiddleware(@Qualifier("eventAsyncExecutor") Executor asyncExecutor) {
        this.asyncExecutor = asyncExecutor;
    }

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {
        if (!(envelope.getMessage() instanceof AsyncEvent)) {
            return stack.next().handle(envelope, stack);
        }

        this.asyncExecutor.execute(() -> {
            try {
                stack.next().handle(envelope, stack);
            } catch (Exception exception) {
                log.error("Async event handlers failed for {}", envelope.getMessage().getClass().getSimpleName(), exception);
            }
        });

        return envelope;
    }
}
