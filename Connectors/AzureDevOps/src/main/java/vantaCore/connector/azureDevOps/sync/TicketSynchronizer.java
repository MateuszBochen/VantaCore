package vantaCore.connector.azureDevOps.sync;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway.RemoteException;
import vantaCore.connector.azureDevOps.azure.AzureDevOpsClient;
import vantaCore.connector.azureDevOps.azure.AzureDevOpsClient.WorkItem;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.config.MirrorConfig.DeleteAction;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping.TypeMapping;
import vantaCore.connector.azureDevOps.mapping.Ticket;
import vantaCore.connector.azureDevOps.mapping.UnmappedTicketException;
import vantaCore.connector.azureDevOps.mapping.WorkItemMapper;
import vantaCore.connector.azureDevOps.state.MirrorState;
import vantaCore.connector.azureDevOps.state.MirrorState.MirroredTicket;
import vantaCore.connector.azureDevOps.state.MirrorState.PendingCreation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/** Makes the work item of one ticket show the given version of it. Repeating it changes nothing. */
@Component
public class TicketSynchronizer {

    public enum Result { CREATED, UPDATED, UNCHANGED, DELETED, STALE, IGNORED }

    private static final Logger log = LoggerFactory.getLogger(TicketSynchronizer.class);
    private static final String TYPE = "System.WorkItemType";
    private static final String STATE = "System.State";
    private static final String TITLE = "System.Title";
    private static final String ASSIGNED_TO = "System.AssignedTo";
    // How far the clocks of the two machines may be apart
    private static final Duration CLOCK_TOLERANCE = Duration.ofMinutes(5);

    private final AzureDevOpsClient azureDevOps;
    private final WorkItemMapper mapper;
    private final MirrorState state;
    private final ObjectMapper objectMapper;

    public TicketSynchronizer(AzureDevOpsClient azureDevOps, WorkItemMapper mapper, MirrorState state, ObjectMapper objectMapper) {
        this.azureDevOps = azureDevOps;
        this.mapper = mapper;
        this.state = state;
        this.objectMapper = objectMapper;
    }

    /**
     * @param emails   e-mails of VantaCore's users, by user id
     * @param sequence the one of the event the ticket comes from, null when it comes from the REST API
     *
     * @throws RemoteException         when Azure DevOps refused the change or cannot be used
     * @throws UnmappedTicketException when its type or status is not in the mapping
     */
    public Result synchronize(ProjectMapping mapping, Ticket ticket, Map<UUID, String> emails, Long sequence) {
        Result result = apply(mapping, ticket, emails, sequence);
        if (result != Result.IGNORED && result != Result.STALE) {
            linkWaitingChildren(mapping, ticket);
        }

        return result;
    }

    private Result apply(ProjectMapping mapping, Ticket ticket, Map<UUID, String> emails, Long sequence) {
        TypeMapping type = mapping.type(ticket.issueTypeId()).orElse(null);
        if (type == null) {
            if (!mapping.ignoredTypes().contains(ticket.issueTypeId())) {
                throw UnmappedTicketException.ofType(ticket);
            }
            return Result.IGNORED;
        }

        Optional<MirroredTicket> known = this.state.find(ticket.id());
        if (this.state.isDeleted(ticket.id()) || (known.isPresent() && isStale(ticket, sequence, known.get()))) {
            return Result.STALE;
        }

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TYPE, type.workItemType());
        fields.putAll(this.mapper.toFields(ticket, type));
        fields.put(ASSIGNED_TO, assignee(mapping, ticket, emails));
        Long parentId = parentWorkItem(mapping, ticket);
        if (ticket.parentId() != null && parentId == null) {
            this.state.waitForParent(ticket.id(), ticket.parentId());
        } else {
            this.state.stopWaitingForParent(ticket.id());
        }
        String hash = hash(fields, parentId);
        if (known.isPresent() && hash.equals(known.get().contentHash())) {
            save(ticket, known.get(), sequence, hash);
            return Result.UNCHANGED;
        }

        MirrorConfig.Azure azure = mapping.azure();
        MirroredTicket mirrored = known.or(() -> recoverCreation(mapping, ticket.id())).orElse(null);
        if (mirrored != null) {
            long id = mirrored.workItemId();
            Sent sent = sendWithAssignee(ticket, fields, values -> this.azureDevOps.updateWorkItem(azure, id, values, parentId));
            save(ticket, mirrored, sequence, sent.complete() ? hash : null);

            return Result.UPDATED;
        }

        // A work item starts in the initial state of its type: Azure DevOps can refuse another one, so
        // the state is a second step.
        Map<String, Object> initial = new LinkedHashMap<>(fields);
        initial.keySet().removeAll(List.of(TYPE, STATE));
        this.state.startCreation(new PendingCreation(ticket.id(), type.workItemType(), (String) fields.get(TITLE), Instant.now()));
        Sent sent;
        try {
            sent = sendWithAssignee(ticket, initial, values -> this.azureDevOps.createWorkItem(azure, type.workItemType(), withoutBlank(values), parentId));
        } catch (RemoteException exception) {
            if (exception.concernsOneTicket()) {
                // refused, so there is nothing to look for later
                this.state.cancelCreation(ticket.id());
            }
            throw exception;
        }
        MirroredTicket created = new MirroredTicket(ticket.id(), mapping.projectId(), sent.workItem().id(), ticket.issueTypeId(), 0, null, null);
        this.state.save(created);
        if (!fields.get(STATE).equals(sent.workItem().state())) {
            this.azureDevOps.updateFields(azure, sent.workItem().id(), Map.of(STATE, fields.get(STATE)));
        }
        save(ticket, created, sequence, sent.complete() ? hash : null);

        return Result.CREATED;
    }

    // After a retry, a parent can come later than its children.
    private void linkWaitingChildren(ProjectMapping mapping, Ticket parent) {
        for (UUID childId : this.state.findWaitingFor(parent.id())) {
            MirroredTicket child = this.state.find(childId).orElse(null);
            Long parentId = this.state.find(parent.id()).map(MirroredTicket::workItemId).orElse(null);
            if (child != null && child.projectId().equals(mapping.projectId())) {
                try {
                    this.azureDevOps.updateWorkItem(mapping.azure(), child.workItemId(), Map.of(), parentId);
                } catch (RemoteException exception) {
                    if (!exception.concernsOneTicket()) {
                        throw exception;
                    }
                    log.warn("The work item {} could not be linked to its parent {}: {}", child.workItemId(), parent.key(), exception.getMessage());
                }
                this.state.save(new MirroredTicket(child.ticketId(), child.projectId(), child.workItemId(), child.issueTypeId(), child.lastSequence(), child.changedAt(), null));
            }
            this.state.stopWaitingForParent(childId);
        }
    }

    /** Does to the work item what the configuration says about deleted tickets. Final: ids are never reused.
     @throws RemoteException when Azure DevOps refused the change or cannot be used */
    public Result delete(ProjectMapping mapping, UUID ticketId) {
        if (this.state.isDeleted(ticketId)) {
            return Result.UNCHANGED;
        }

        MirroredTicket mirrored = this.state.find(ticketId).or(() -> recoverCreation(mapping, ticketId)).orElse(null);
        if (mirrored != null) {
            try {
                if (mapping.onDelete().action() == DeleteAction.DELETE) {
                    this.azureDevOps.deleteWorkItem(mapping.azure(), mirrored.workItemId());
                } else {
                    String deletedState = mapping.type(mirrored.issueTypeId()).map(TypeMapping::deletedState).orElse(mapping.onDelete().state());
                    this.azureDevOps.updateFields(mapping.azure(), mirrored.workItemId(), Map.of(STATE, deletedState));
                }
            } catch (RemoteException exception) {
                // somebody deleted it in Azure DevOps already
                if (exception.status() != 404) {
                    throw exception;
                }
            }
        }
        // Also when it was not mirrored: its creation may still be waiting for a retry.
        this.state.stopWaitingForParent(ticketId);
        this.state.markDeleted(ticketId, Instant.now());

        return mirrored == null ? Result.IGNORED : Result.DELETED;
    }

    // The sequence orders the events. Between an event and the REST API only the time of the change can be
    // compared, in milliseconds as the database of VantaCore rounds what an event has in full.
    private static boolean isStale(Ticket ticket, Long sequence, MirroredTicket known) {
        if (sequence != null && sequence <= known.lastSequence()) {
            return true;
        }

        return ticket.changedAt() != null && known.changedAt() != null
            && ticket.changedAt().truncatedTo(ChronoUnit.MILLIS).isBefore(known.changedAt().truncatedTo(ChronoUnit.MILLIS));
    }

    /** complete: false when the assignee had to be left out */
    private record Sent(WorkItem workItem, boolean complete) {
    }

    // Azure DevOps refuses the whole work item when it doesn't know the assignee. Better unassigned than missing.
    private Sent sendWithAssignee(Ticket ticket, Map<String, Object> fields, Function<Map<String, Object>, WorkItem> request) {
        try {
            return new Sent(request.apply(fields), true);
        } catch (RemoteException exception) {
            String assignee = (String) fields.getOrDefault(ASSIGNED_TO, "");
            if (exception.status() != 400 || assignee.isEmpty()) {
                throw exception;
            }
            Map<String, Object> unassigned = new LinkedHashMap<>(fields);
            unassigned.put(ASSIGNED_TO, "");
            WorkItem workItem = request.apply(unassigned);
            log.warn("{} is mirrored without its assignee, whom Azure DevOps refused: {}", ticket.key(), exception.getMessage());

            return new Sent(workItem, false);
        }
    }

    /** The work item of a creation whose answer never arrived, if Azure DevOps did carry it out. */
    private Optional<MirroredTicket> recoverCreation(ProjectMapping mapping, UUID ticketId) {
        return this.state.findPendingCreation(ticketId).flatMap(pending -> this.azureDevOps
            .findCreated(mapping.azure(), pending.workItemType(), pending.title(), pending.startedAt().minus(CLOCK_TOLERANCE)).stream()
            .filter(id -> !this.state.isMirrored(mapping.projectId(), id))
            .findFirst()
            .map(id -> {
                MirroredTicket recovered = new MirroredTicket(ticketId, mapping.projectId(), id, null, 0, null, null);
                this.state.save(recovered);
                log.info("\"{}\" already has the work item {}, created before an interruption", pending.title(), id);

                return recovered;
            }));
    }

    private void save(Ticket ticket, MirroredTicket mirrored, Long sequence, String hash) {
        MirroredTicket saved = new MirroredTicket(mirrored.ticketId(), mirrored.projectId(), mirrored.workItemId(), ticket.issueTypeId(),
            sequence == null ? mirrored.lastSequence() : sequence, ticket.changedAt(), hash);
        if (!saved.equals(mirrored)) {
            this.state.save(saved);
        }
    }

    // The parent can be missing: ignored by the mapping, refused by Azure DevOps, or in another project.
    private Long parentWorkItem(ProjectMapping mapping, Ticket ticket) {
        if (ticket.parentId() == null) {
            return null;
        }

        return this.state.find(ticket.parentId())
            .filter(parent -> parent.projectId().equals(mapping.projectId()))
            .map(MirroredTicket::workItemId)
            .orElse(null);
    }

    // A work item has one assignee, a ticket can have several: always the same one is taken.
    private static String assignee(ProjectMapping mapping, Ticket ticket, Map<UUID, String> emails) {
        return ticket.assigneeIds().stream()
            .map(emails::get)
            .filter(Objects::nonNull)
            .map(email -> email.toLowerCase(Locale.ROOT))
            .sorted()
            .findFirst()
            .map(email -> mapping.users().getOrDefault(email, email))
            .orElse("");
    }

    private static Map<String, Object> withoutBlank(Map<String, Object> fields) {
        Map<String, Object> present = new LinkedHashMap<>(fields);
        present.values().removeIf(""::equals);

        return present;
    }

    private String hash(Map<String, Object> fields, Long parentId) {
        Map<String, Object> content = new LinkedHashMap<>(fields);
        content.put("parent", parentId);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(this.objectMapper.writeValueAsString(content).getBytes(StandardCharsets.UTF_8)));
        } catch (JsonProcessingException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
