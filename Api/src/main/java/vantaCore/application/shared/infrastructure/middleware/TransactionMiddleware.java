package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import vantaCore.application.shared.domain.bus.NotTransactional;
import vantaCore.application.shared.domain.event.StateChanging;

/** Runs every command, and every @StateChanging query, in one database transaction - together with
 everything it causes synchronously (nested commands, synchronous event handlers, the event
 envelopes' sinks), so a failure anywhere rolls all of it back. Outermost middleware (first in messenger.buses, application.yml), so
 validation, authorization and the domain-event guard run inside it too: a guard violation in strict
 mode rolls the change back.

 A message dispatched while a transaction is already active (nested command) just joins it - no
 participation boundary of its own, so a nested failure the caller deliberately catches doesn't mark
 the whole transaction rollback-only. Exceptions pass through unchanged (a 422 stays a 422).
 Side effects leaving the transaction (background pools, WebSocket pushes) are deferred to after
 commit - see AfterCommit. Opt out per message class with @NotTransactional(reason). */
@Service
public class TransactionMiddleware implements Middleware {

    private final TransactionTemplate transactionTemplate;

    public TransactionMiddleware(TransactionTemplate transactionTemplate) {
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {
        if (!isTransactional(envelope.getMessage().getClass()) || TransactionSynchronizationManager.isActualTransactionActive()) {
            return stack.next().handle(envelope, stack);
        }

        return this.transactionTemplate.execute(status -> stack.next().handle(envelope, stack));
    }

    private boolean isTransactional(Class<?> messageClass) {
        if (messageClass.isAnnotationPresent(NotTransactional.class)) {
            return false;
        }

        return messageClass.getSimpleName().endsWith("Command") || messageClass.isAnnotationPresent(StateChanging.class);
    }
}
