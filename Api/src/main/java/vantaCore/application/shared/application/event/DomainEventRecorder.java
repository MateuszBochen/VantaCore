package vantaCore.application.shared.application.event;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Callable;

/** Counts the domain events dispatched while a command/query is being handled, so
 RequireDomainEventMiddleware can tell whether it raised any.

 Frames nest: every command/query on the stack gets its own frame, and an event counts for every
 open frame on the thread - so an event raised by a nested command (a bulk update's per-ticket
 UpsertTicketCommand) counts both for that command and for the bulk query around it. Events
 raised on other threads (async handlers, background workers) don't count for the caller. */
public final class DomainEventRecorder {

    private static final ThreadLocal<Deque<int[]>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);

    private DomainEventRecorder() {
    }

    public static void recordEvent() {
        for (int[] frame : FRAMES.get()) {
            frame[0]++;
        }
    }

    /** Runs action in a new frame and returns how many events were dispatched during it. */
    public static <T> Recorded<T> record(Callable<T> action) throws Exception {
        int[] frame = new int[1];
        Deque<int[]> frames = FRAMES.get();
        frames.push(frame);
        try {
            T result = action.call();
            return new Recorded<>(result, frame[0]);
        } finally {
            frames.pop();
            if (frames.isEmpty()) {
                FRAMES.remove();
            }
        }
    }

    public record Recorded<T>(T result, int eventCount) {
    }
}
