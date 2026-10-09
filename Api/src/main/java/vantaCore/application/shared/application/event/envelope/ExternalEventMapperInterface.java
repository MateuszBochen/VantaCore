package vantaCore.application.shared.application.event.envelope;

import java.util.List;

/** Implemented once per module, in its infrastructure layer, listing the external mappings of the
 domain events that module publishes. Every implementation is collected by EventEnvelopeFactory. */
public interface ExternalEventMapperInterface {

    List<ExternalEventMapping<?>> mappings();
}
