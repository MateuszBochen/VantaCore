package vantaCore.application.shared.infrastructure.bus;

import io.github.mateuszbochen.messenger.HandlingBus;
import io.github.mateuszbochen.messenger.MessageBus;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import vantaCore.application.shared.application.query.QueryBusInterface;

/** Adapter over the "query-bus" of messenger-java (see messenger.buses in application.yml). */
@Service
final public class QueryBus implements QueryBusInterface {

    private final HandlingBus handlingBus;

    QueryBus(@Qualifier("query-bus") MessageBus messageBus) {
        this.handlingBus = new HandlingBus(messageBus);
    }

    @Override
    public <T, R> R ask(T query) throws Exception {
        return this.handlingBus.handle(query);
    }
}
