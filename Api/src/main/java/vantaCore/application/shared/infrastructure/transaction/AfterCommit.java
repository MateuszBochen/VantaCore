package vantaCore.application.shared.infrastructure.transaction;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Runs a side effect that leaves the transaction - a task handed to another thread, a WebSocket
 push - only once the current transaction has committed, so whatever it does sees the committed
 data, and is dropped altogether if the transaction rolls back. Outside a transaction it runs
 immediately, same as before transactions existed. */
public final class AfterCommit {

    private AfterCommit() {
    }

    public static void run(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
