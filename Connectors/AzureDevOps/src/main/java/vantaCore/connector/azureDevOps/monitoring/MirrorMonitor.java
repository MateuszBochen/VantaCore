package vantaCore.connector.azureDevOps.monitoring;

import io.github.mateuszbochen.messenger.spring.Messenger;
import io.github.mateuszbochen.messenger.transport.MessageCountAware;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** What an operator has to know: /actuator/health and /actuator/prometheus. The health is DOWN when events
 cannot be applied at all, or a project no longer fits its mapping. A refused event only shows in the details, as the other ones go on. */
@Component
public class MirrorMonitor implements HealthIndicator {

    private static final String EVENTS = "events";
    private static final String FAILED = "failed";

    private record Outage(String reason, Instant since) {
    }

    private final Messenger messenger;
    private final MeterRegistry registry;
    private volatile boolean queuesDeclared = false;
    private final Map<UUID, List<String>> mappingProblems = new ConcurrentHashMap<>();
    private volatile Outage outage;
    private volatile long lastSequence = 0;
    private volatile double lastDelay = 0;

    public MirrorMonitor(Messenger messenger, MeterRegistry registry) {
        this.messenger = messenger;
        this.registry = registry;
        Gauge.builder("mirror.events.waiting", () -> countOrNaN(EVENTS)).description("Events in the queue, without the ones waiting for a retry").register(registry);
        Gauge.builder("mirror.events.failed", () -> countOrNaN(FAILED)).description("Events that failed for good").register(registry);
        Gauge.builder("mirror.mapping.problems", () -> this.mappingProblems.values().stream().mapToInt(List::size).sum()).description("What mirror.yml lacks since the settings of a project changed").register(registry);
        Gauge.builder("mirror.last.sequence", () -> this.lastSequence).description("Highest sequence applied since the start").register(registry);
        Gauge.builder("mirror.last.delay", () -> this.lastDelay).baseUnit("seconds").description("From the last applied change in VantaCore to Azure DevOps").register(registry);
    }

    /** Counting declares the queues, which must not happen before the configuration was checked. */
    public void queuesDeclared() {
        this.queuesDeclared = true;
    }

    /** outcome: what happened to the ticket */
    public void applied(Enum<?> outcome, Long sequence, Instant occurredAt) {
        this.outage = null;
        this.lastSequence = Math.max(this.lastSequence, sequence == null ? 0 : sequence);
        if (occurredAt != null) {
            this.lastDelay = Duration.between(occurredAt, Instant.now()).toMillis() / 1000.0;
        }
        count(outcome.name());
    }

    /** problems: empty when the mapping fits */
    public void mappingChecked(UUID projectId, List<String> problems) {
        this.mappingProblems.put(projectId, problems);
    }

    /** The event is set aside. */
    public void failed() {
        count("failed");
    }

    /** One of the applications cannot be used: the event is tried again. */
    public void postponed(String reason) {
        Outage current = this.outage;
        this.outage = new Outage(reason, current == null ? Instant.now() : current.since());
        count("postponed");
    }

    @Override
    public Health health() {
        Health.Builder health = Health.up().withDetail("lastSequence", this.lastSequence);
        if (this.queuesDeclared) {
            try {
                health.withDetail("waitingEvents", size(EVENTS)).withDetail("failedEvents", size(FAILED));
            } catch (RuntimeException exception) {
                return health.down().withDetail("rabbitmq", "cannot be reached").build();
            }
        }
        List<String> problems = this.mappingProblems.values().stream().flatMap(List::stream).toList();
        if (!problems.isEmpty()) {
            health.down().withDetail("mappingProblems", problems);
        }
        Outage current = this.outage;
        if (current != null) {
            health.down().withDetail("problem", current.reason()).withDetail("since", current.since().toString());
        }

        return health.build();
    }

    private void count(String outcome) {
        this.registry.counter("mirror.events.handled", "outcome", outcome.toLowerCase(Locale.ROOT)).increment();
    }

    private double countOrNaN(String transport) {
        try {
            return this.queuesDeclared ? size(transport) : Double.NaN;
        } catch (RuntimeException exception) {
            return Double.NaN;
        }
    }

    private int size(String transport) {
        return ((MessageCountAware) this.messenger.getTransports().get(transport)).getMessageCount();
    }
}
