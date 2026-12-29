package vantaCore.application.shared.application.event;

import io.github.mateuszbochen.messenger.handler.MessageHandler;

/**
 * E - event type which is handled by this listener.
 * Unlike CommandHandlerInterface/QueryHandlerInterface, more than one EventHandlerInterface can
 * exist for the same event type - events are fan-out, not single-dispatch.
 */
public interface EventHandlerInterface<E> extends MessageHandler<E, Void> {
}
