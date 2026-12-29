package vantaCore.application.shared.infrastructure.bus;

import io.github.mateuszbochen.messenger.HandlingBus;
import io.github.mateuszbochen.messenger.MessageBus;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import vantaCore.application.shared.application.command.CommandBusInterface;

/** Adapter over the "command-bus" of messenger-java (see messenger.buses in application.yml). */
@Service
final public class CommandBus implements CommandBusInterface {

    private final HandlingBus handlingBus;

    CommandBus(@Qualifier("command-bus") MessageBus messageBus) {
        this.handlingBus = new HandlingBus(messageBus);
    }

    @Override
    public <T> void handle(T message) throws Exception {
        this.handlingBus.handle(message);
    }
}
