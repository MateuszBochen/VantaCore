package vantaCore.application.shared.application.event.envelope;

import java.util.UUID;

/** What the event is about. projectId lets consumers filter/route per project without reading the
 payload; null only for events that genuinely aren't project-scoped. */
public record EventAggregate(String type, UUID id, UUID projectId) {
}
