package vantaCore.application.shared.application.query;

import io.github.mateuszbochen.messenger.handler.MessageHandler;

/**
 * Q - query name
 * R - query result, must be Item<T> or Collection<T>
 */
public interface QueryHandlerInterface<Q, R extends QueryResult> extends MessageHandler<Q, R> {
}