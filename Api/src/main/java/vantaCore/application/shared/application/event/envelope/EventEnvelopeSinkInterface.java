package vantaCore.application.shared.application.event.envelope;

/** Receives every built envelope, synchronously, on the dispatching thread (so inside the caller's
 transaction once handlers are transactional). The transactional outbox will be one implementation;
 for now only a dev-profile logging sink exists. */
public interface EventEnvelopeSinkInterface {

    void accept(EventEnvelope envelope);
}
