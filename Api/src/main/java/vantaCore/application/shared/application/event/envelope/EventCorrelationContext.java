package vantaCore.application.shared.application.event.envelope;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;

/** Thread-bound correlation/causation for event envelopes.

 correlationId ties together everything one top-level operation caused: opened by
 CorrelationMiddleware for the outermost command/query on a thread and inherited by every nested
 command and event dispatched on that thread - so a bulk update's per-ticket commands share it for
 free. Background work that should read as one operation opens its own (an import job uses its job
 id).

 causationId is the id of the event whose (synchronous) handler is currently running - events raised
 by commands that handler dispatches record it. Not propagated to async handlers / other threads:
 work hopping to another thread starts a fresh correlation there.

 Every scope is restored in finally, so nothing leaks into the next task of a pooled thread. */
public final class EventCorrelationContext {

    private record Scope(UUID correlationId, UUID causationId) {
    }

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private EventCorrelationContext() {
    }

    public static Optional<UUID> correlationId() {
        return Optional.ofNullable(CURRENT.get()).map(Scope::correlationId);
    }

    public static Optional<UUID> causationId() {
        return Optional.ofNullable(CURRENT.get()).map(Scope::causationId);
    }

    /** Runs action with correlationId as the current correlation (no causation). */
    public static void runWithCorrelation(UUID correlationId, Runnable action) {
        Scope previous = CURRENT.get();
        CURRENT.set(new Scope(correlationId, null));
        try {
            action.run();
        } finally {
            restore(previous);
        }
    }

    /** Runs action with the given correlation and causation - used around an event's handlers. */
    public static <T> T call(UUID correlationId, UUID causationId, Callable<T> action) throws Exception {
        Scope previous = CURRENT.get();
        CURRENT.set(new Scope(correlationId, causationId));
        try {
            return action.call();
        } finally {
            restore(previous);
        }
    }

    private static void restore(Scope previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
