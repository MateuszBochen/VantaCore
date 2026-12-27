package vantaCore.application.shared.application.messaging;

/** Port to the message broker (ADR-002). publish() returns only once the broker has confirmed the
 message - the outbox relay marks a row published right after - and throws if it couldn't. */
public interface MessagePublisherInterface {

    void publish(OutboxMessage message);
}
