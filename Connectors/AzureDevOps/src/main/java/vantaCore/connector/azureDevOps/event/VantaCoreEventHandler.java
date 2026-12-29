package vantaCore.connector.azureDevOps.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.mateuszbochen.messenger.annotation.AsMessageHandler;
import io.github.mateuszbochen.messenger.exception.RecoverableMessageHandlingException;
import io.github.mateuszbochen.messenger.exception.UnrecoverableMessageHandlingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway.RemoteException;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping;
import vantaCore.connector.azureDevOps.mapping.Ticket;
import vantaCore.connector.azureDevOps.mapping.UnmappedTicketException;
import vantaCore.connector.azureDevOps.monitoring.MirrorMonitor;
import vantaCore.connector.azureDevOps.state.MirrorState;
import vantaCore.connector.azureDevOps.sync.Mirror;
import vantaCore.connector.azureDevOps.sync.TicketSynchronizer;
import vantaCore.connector.azureDevOps.sync.TicketSynchronizer.Result;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Applies one event. It is acknowledged once this returns, so after Azure DevOps confirmed the change;
 an event that is delivered again changes nothing. */
@Component
@AsMessageHandler(method = "handle")
public class VantaCoreEventHandler {

    private static final Logger log = LoggerFactory.getLogger(VantaCoreEventHandler.class);
    // The other ticket.* events don't carry a ticket, only values that are not mirrored
    private static final Set<String> WITH_TICKET = Set.of(
        "ticket.created", "ticket.changed", "ticket.status-changed", "ticket.custom-field-changed", "ticket.users-mentioned"
    );
    private static final Duration KEEP_PROCESSED = Duration.ofDays(30);
    private static final int PURGE_EVERY = 1000;

    private final Mirror mirror;
    private final TicketSynchronizer synchronizer;
    private final MirrorState state;
    private final ObjectMapper objectMapper;
    private final MirrorMonitor monitor;
    private int handled = 0;

    public VantaCoreEventHandler(
        Mirror mirror,
        TicketSynchronizer synchronizer,
        MirrorState state,
        ObjectMapper objectMapper,
        MirrorMonitor monitor
    ) {
        this.mirror = mirror;
        this.synchronizer = synchronizer;
        this.state = state;
        this.objectMapper = objectMapper;
        this.monitor = monitor;
    }

    public void handle(VantaCoreEvent event) {
        ProjectMapping mapping = event.aggregate() == null ? null : this.mirror.mapping(event.aggregate().projectId()).orElse(null);
        if (mapping == null || this.state.isProcessed(event.eventId())) {
            return;
        }

        try {
            apply(event, mapping);
        } catch (UnmappedTicketException exception) {
            this.monitor.failed();
            throw new UnrecoverableMessageHandlingException(describe(event) + ": " + exception.getMessage(), exception);
        } catch (RemoteException exception) {
            String message = describe(event) + ": " + exception.getMessage();
            if (exception.concernsOneTicket()) {
                this.monitor.failed();
                throw new UnrecoverableMessageHandlingException(message, exception);
            }
            // An outage or an expired token says nothing about the event: it waits for as long as it takes.
            // How long before each try is up to the retry strategy of the transport.
            this.monitor.postponed(exception.getMessage());
            throw new RecoverableMessageHandlingException(message, exception, null, true);
        }

        this.state.markProcessed(event.eventId(), Instant.now());
        if (this.handled++ % PURGE_EVERY == 0) {
            this.state.purgeProcessed(Instant.now().minus(KEEP_PROCESSED));
        }
    }

    private void apply(VantaCoreEvent event, ProjectMapping mapping) {
        if (event.type().equals("project.settings-changed")) {
            List<String> problems = this.mirror.refresh(mapping.projectId());
            this.monitor.mappingChecked(mapping.projectId(), problems);
            if (problems.isEmpty()) {
                log.info("The settings of the project \"{}\" changed, the mapping still fits", mapping.projectName());
            } else {
                log.error("The settings of the project \"{}\" changed and no longer fit the mapping. Fix mirror.yml and restart the mirror:\n  - {}",
                    mapping.projectName(), String.join("\n  - ", problems));
            }
            return;
        }
        if (!event.type().equals("ticket.deleted") && !WITH_TICKET.contains(event.type())) {
            return;
        }
        if (this.mirror.isServiceUser(event.actor() == null ? null : event.actor().userId())) {
            log.debug("{} was caused by the mirror itself", describe(event));
            return;
        }

        Result result;
        if (event.type().equals("ticket.deleted")) {
            result = this.synchronizer.delete(mapping, event.aggregate().id());
        } else {
            Ticket ticket = ticket(event);
            result = this.synchronizer.synchronize(mapping, ticket, this.mirror.emails(ticket.assigneeIds()), event.sequence());
        }
        this.monitor.applied(result, event.sequence(), event.occurredAt());
        log.info("{}: {}", describe(event), result);
    }

    private Ticket ticket(VantaCoreEvent event) {
        try {
            Ticket ticket = event.payload() == null ? null : this.objectMapper.treeToValue(event.payload().snapshot(), Ticket.class);
            if (ticket != null) {
                return ticket;
            }
        } catch (JsonProcessingException exception) {
            throw new UnrecoverableMessageHandlingException(describe(event) + " has a snapshot that is not a ticket", exception);
        }

        throw new UnrecoverableMessageHandlingException(describe(event) + " has no snapshot");
    }

    private static String describe(VantaCoreEvent event) {
        String key = event.payload() == null ? "" : event.payload().snapshot() != null && event.payload().snapshot().hasNonNull("key")
            ? event.payload().snapshot().path("key").asText()
            : event.payload().data() == null ? "" : event.payload().data().path("key").asText("");

        return event.type() + " " + (key.isEmpty() ? event.aggregate().id() : key) + " (sequence " + event.sequence() + ")";
    }
}
