package vantaCore.application.shared.infrastructure.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventEnvelope;
import vantaCore.application.shared.application.event.envelope.EventEnvelopeSinkInterface;

/** Dev-only: logs every envelope as JSON, so the external contract can be inspected before anything
 actually publishes it (outbox/broker). */
@Component
@Profile("dev")
public class LoggingEventEnvelopeSink implements EventEnvelopeSinkInterface {

    private static final Logger log = LoggerFactory.getLogger(LoggingEventEnvelopeSink.class);

    private final ObjectMapper objectMapper;

    public LoggingEventEnvelopeSink(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void accept(EventEnvelope envelope) {
        try {
            log.info("Event envelope {}: {}", envelope.type(), this.objectMapper.writeValueAsString(envelope));
        } catch (JsonProcessingException exception) {
            log.warn("Could not serialize event envelope {}", envelope.type(), exception);
        }
    }
}
