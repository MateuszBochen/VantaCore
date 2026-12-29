package vantaCore.application.shared.infrastructure.bus;

import io.github.mateuszbochen.messenger.MessageBus;
import io.github.mateuszbochen.messenger.exception.HandlerFailedException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import vantaCore.application.shared.application.event.EventBusInterface;

/** Adapter over the "event-bus" of messenger-java (see messenger.buses in application.yml). */
@Service
final public class EventBus implements EventBusInterface {

    private final MessageBus messageBus;

    EventBus(@Qualifier("event-bus") MessageBus messageBus) {
        this.messageBus = messageBus;
    }

    @Override
    public <E> void dispatch(E event) {
        try {
            this.messageBus.dispatch(event);
        } catch (HandlerFailedException exception) {
            // Only when several handlers failed (the bus unwraps a single failure itself). The first
            // one is the cause the caller should see, so that a 422 stays a 422.
            for (Throwable failure : exception.getWrappedExceptions().values()) {
                if (failure instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
            }
            throw exception;
        }
    }
}
