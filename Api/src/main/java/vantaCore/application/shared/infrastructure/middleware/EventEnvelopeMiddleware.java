package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import vantaCore.application.shared.application.event.envelope.EventCorrelationContext;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.event.envelope.EventEnvelopeSinkInterface;
import vantaCore.application.shared.infrastructure.event.EventEnvelopeFactory;

import java.util.List;
import java.util.Optional;

/** Runs for every dispatched event, before its handlers: builds the external envelope (on the
 dispatching thread, where actor and correlation are known), hands it to every sink, then runs the
 handlers with this event as the causation - so commands its synchronous handlers dispatch produce
 events that point back to it.

 A middleware rather than a catch-all event handler: it has to wrap the handlers, not run next to them. */
@Service
public class EventEnvelopeMiddleware implements Middleware {

    private final EventEnvelopeFactory envelopeFactory;
    private final List<EventEnvelopeSinkInterface> sinks;

    public EventEnvelopeMiddleware(EventEnvelopeFactory envelopeFactory, List<EventEnvelopeSinkInterface> sinks) {
        this.envelopeFactory = envelopeFactory;
        this.sinks = sinks;
    }

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {
        // Some mappings read the database (e.g. a comment's projectId) - don't pay for envelopes
        // nobody receives.
        if (this.sinks.isEmpty()) {
            return stack.next().handle(envelope, stack);
        }

        Optional<EventEnvelope> eventEnvelope = this.envelopeFactory.build(envelope.getMessage());
        if (eventEnvelope.isEmpty()) {
            return stack.next().handle(envelope, stack);
        }

        EventEnvelope built = eventEnvelope.get();
        for (EventEnvelopeSinkInterface sink : this.sinks) {
            sink.accept(built);
        }

        return EventCorrelationContext.call(built.correlationId(), built.eventId(), () -> stack.next().handle(envelope, stack));
    }
}
