package vantaCore.connector.azureDevOps.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway.RemoteException;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping;
import vantaCore.connector.azureDevOps.mapping.Ticket;
import vantaCore.connector.azureDevOps.mapping.UnmappedTicketException;
import vantaCore.connector.azureDevOps.sync.TicketSynchronizer.Result;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreClient;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Mirrors every ticket of a project, parents before their children. Runs at every start: what is
 already mirrored costs no request to Azure DevOps, so an interrupted run just continues.
 The queue must exist before. The REST API doesn't tell the outbox sequence it corresponds to, but every
 change made after the queue was declared is in the queue too: nothing is missed, and
 MirroredTicket.changedAt tells the older versions apart. */
@Component
public class InitialSync {

    private static final Logger log = LoggerFactory.getLogger(InitialSync.class);
    private static final int PROGRESS_STEP = 100;

    private final VantaCoreClient vantaCore;
    private final TicketSynchronizer synchronizer;

    public InitialSync(VantaCoreClient vantaCore, TicketSynchronizer synchronizer) {
        this.vantaCore = vantaCore;
        this.synchronizer = synchronizer;
    }

    /** results: number of tickets by outcome, failed: tickets that Azure DevOps refused */
    public record Summary(Map<Result, Integer> results, int failed) {
    }

    /** @throws RemoteException when one of the applications cannot be used, unlike when a ticket is refused */
    public Summary run(MirrorConfig.VantaCore connection, ProjectMapping mapping) {
        Map<UUID, String> emails = this.vantaCore.getEmails(connection);
        Map<Result, Integer> results = new EnumMap<>(Result.class);
        int failed = 0;
        int done = 0;
        Set<UUID> seen = new HashSet<>();
        Deque<Ticket> waiting = new ArrayDeque<>(this.vantaCore.getTickets(connection, mapping.projectId(), null));
        while (!waiting.isEmpty()) {
            Ticket ticket = waiting.poll();
            // a ticket that moved to another parent meanwhile is found twice
            if (!seen.add(ticket.id())) {
                continue;
            }
            try {
                results.merge(this.synchronizer.synchronize(mapping, ticket, emails, null), 1, Integer::sum);
            } catch (RemoteException exception) {
                if (!exception.concernsOneTicket()) {
                    throw exception;
                }
                failed++;
                log.error("{} could not be mirrored: {}", ticket.key(), exception.getMessage());
            } catch (UnmappedTicketException exception) {
                failed++;
                log.error("{} could not be mirrored: {}", ticket.key(), exception.getMessage());
            }
            if (ticket.childCount() > 0) {
                waiting.addAll(this.vantaCore.getTickets(connection, mapping.projectId(), ticket.id()));
            }
            if (++done % PROGRESS_STEP == 0) {
                log.info("Project \"{}\": {} tickets so far, {} known to be left", mapping.projectName(), done, waiting.size());
            }
        }
        log.info("Project \"{}\": {} tickets read, {}, failed: {}", mapping.projectName(), done, results, failed);

        return new Summary(results, failed);
    }
}
