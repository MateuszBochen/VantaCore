package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vantaCore.application.messageBus.Envelope;
import vantaCore.application.messageBus.middleware.middlewareStack.MiddlewareStackInterface;
import vantaCore.application.shared.domain.bus.NotTransactional;
import vantaCore.application.shared.domain.bus.middleware.CommandMiddlewareInterface;
import vantaCore.application.shared.domain.bus.middleware.QueryMiddlewareInterface;
import vantaCore.application.shared.domain.event.StateChanging;

/** Runs every command, and every @StateChanging query, in one database transaction - together with
 everything it causes synchronously (nested commands, synchronous event handlers, the event
 envelopes' sinks), so a failure anywhere rolls all of it back. Outermost middleware (@Order), so
 validation, authorization and the domain-event guard run inside it too: a guard violation in strict
 mode rolls the change back.

 A message dispatched while a transaction is already active (nested command) just joins it - no
 participation boundary of its own, so a nested failure the caller deliberately catches doesn't mark
 the whole transaction rollback-only. Exceptions pass through unchanged (a 422 stays a 422).
 Side effects leaving the transaction (background pools, WebSocket pushes) are deferred to after
 commit - see AfterCommit. Opt out per message class with @NotTransactional(reason). */
@Service
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TransactionMiddleware implements CommandMiddlewareInterface, QueryMiddlewareInterface {

    private final TransactionTemplate transactionTemplate;

    public TransactionMiddleware(TransactionTemplate transactionTemplate) {
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public Envelope<Object, Object> handle(Envelope<Object, Object> envelope, MiddlewareStackInterface stack) throws Exception {
        if (!isTransactional(envelope.getMessage().getClass()) || TransactionSynchronizationManager.isActualTransactionActive()) {
            return stack.next(envelope);
        }

        try {
            return this.transactionTemplate.execute(status -> {
                try {
                    return stack.next(envelope);
                } catch (RuntimeException exception) {
                    throw exception;
                } catch (Exception exception) {
                    throw new CheckedExceptionCarrier(exception);
                }
            });
        } catch (CheckedExceptionCarrier carrier) {
            throw carrier.checked;
        }
    }

    private boolean isTransactional(Class<?> messageClass) {
        if (messageClass.isAnnotationPresent(NotTransactional.class)) {
            return false;
        }

        return messageClass.getSimpleName().endsWith("Command") || messageClass.isAnnotationPresent(StateChanging.class);
    }

    /** TransactionCallback can't throw checked exceptions - carries one out (rolling back on the way)
     so it's rethrown as itself. */
    private static final class CheckedExceptionCarrier extends RuntimeException {
        private final Exception checked;

        private CheckedExceptionCarrier(Exception checked) {
            super(checked);
            this.checked = checked;
        }
    }
}
