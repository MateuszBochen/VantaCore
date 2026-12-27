package vantaCore.application.shared.application.event;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Callable;

/** Counts the domain events dispatched while a command/query is being handled, so
 RequireDomainEventMiddleware can tell whether it raised any.

 Frames nest: every command/query on the stack gets its own frame, and an event counts for every
 open frame on the thread - so an event raised by a nested command (a bulk update's per-ticket
 UpsertTicketCommand) counts both for that command and for the bulk query around it. Events
 raised on other threads (async handlers, background workers) don't count for the caller.

 A handler whose operation turned out to change nothing (a save identical to what's stored, a zero
 delta, a muted notification) calls nothingChanged() - "no event" is then the correct outcome, not a
 violation. It marks only the innermost frame, i.e. the handler that called it. */
public final class DomainEventRecorder {

    private static final class Frame {
        private int eventCount;
        private boolean nothingChanged;
    }

    private static final ThreadLocal<Deque<Frame>> FRAMES = ThreadLocal.withInitial(ArrayDeque::new);

    private DomainEventRecorder() {
    }

    public static void recordEvent() {
        for (Frame frame : FRAMES.get()) {
            frame.eventCount++;
        }
    }

    /** Declares that the operation currently being handled changed no state. No-op outside a frame. */
    public static void nothingChanged() {
        Frame frame = FRAMES.get().peek();
        if (frame != null) {
            frame.nothingChanged = true;
        }
    }

    /** Runs action in a new frame and returns what was recorded during it. */
    public static <T> Recorded<T> record(Callable<T> action) throws Exception {
        Frame frame = new Frame();
        Deque<Frame> frames = FRAMES.get();
        frames.push(frame);
        try {
            T result = action.call();
            return new Recorded<>(result, frame.eventCount, frame.nothingChanged);
        } finally {
            frames.pop();
            if (frames.isEmpty()) {
                FRAMES.remove();
            }
        }
    }

    public record Recorded<T>(T result, int eventCount, boolean nothingChanged) {
    }
}
