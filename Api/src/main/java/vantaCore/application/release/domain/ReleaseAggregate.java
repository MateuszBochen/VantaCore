package vantaCore.application.release.domain;

import vantaCore.application.release.domain.vo.ReleaseId;
import vantaCore.application.release.domain.vo.ReleaseStatus;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class ReleaseAggregate {
    private final ReleaseId id;
    private final UUID projectId;
    private final LocalDate plannedReleaseDate;
    /** ISO-8601 duration string (e.g. "P2W") for the planned post-release after-care window, or
     null when none is planned. Kept as the raw string the client sent - see UpsertReleaseRequest. */
    private final String afterCarePeriod;
    private final ReleaseStatus status;
    private final String versionNumber;
    private final String name;
    private final Set<UUID> ticketIds;

    private ReleaseAggregate(
        ReleaseId id,
        UUID projectId,
        LocalDate plannedReleaseDate,
        String afterCarePeriod,
        ReleaseStatus status,
        String versionNumber,
        String name,
        Set<UUID> ticketIds
    ) {
        this.id = id;
        this.projectId = projectId;
        this.plannedReleaseDate = plannedReleaseDate;
        this.afterCarePeriod = afterCarePeriod;
        this.status = status;
        this.versionNumber = versionNumber;
        this.name = name;
        this.ticketIds = ticketIds == null ? Set.of() : Set.copyOf(ticketIds);
    }

    /** A brand-new release - also used to rebuild one from storage, since every field is supplied
     either way. */
    public static ReleaseAggregate newRelease(
        ReleaseId id,
        UUID projectId,
        LocalDate plannedReleaseDate,
        String afterCarePeriod,
        ReleaseStatus status,
        String versionNumber,
        String name,
        Set<UUID> ticketIds
    ) {
        return new ReleaseAggregate(id, projectId, plannedReleaseDate, afterCarePeriod, status, versionNumber, name, ticketIds);
    }

    /** Replaces this release's editable fields - id/projectId are fixed for the release's lifetime
     and always carry over from the current instance, never from the caller. */
    public ReleaseAggregate changeRelease(
        LocalDate plannedReleaseDate,
        String afterCarePeriod,
        ReleaseStatus status,
        String versionNumber,
        String name,
        Set<UUID> ticketIds
    ) {
        return new ReleaseAggregate(this.id, this.projectId, plannedReleaseDate, afterCarePeriod, status, versionNumber, name, ticketIds);
    }

    /** Which fields differ from `previous` - empty when an edit changed nothing. */
    public List<String> changedSince(ReleaseAggregate previous) {
        List<String> changed = new ArrayList<>();
        addIfChanged(changed, "plannedReleaseDate", this.plannedReleaseDate, previous.plannedReleaseDate);
        addIfChanged(changed, "afterCarePeriod", this.afterCarePeriod, previous.afterCarePeriod);
        addIfChanged(changed, "status", this.status, previous.status);
        addIfChanged(changed, "versionNumber", this.versionNumber, previous.versionNumber);
        addIfChanged(changed, "name", this.name, previous.name);
        addIfChanged(changed, "ticketIds", this.ticketIds, previous.ticketIds);
        return changed;
    }

    private static void addIfChanged(List<String> changed, String field, Object current, Object previous) {
        if (!Objects.equals(current, previous)) {
            changed.add(field);
        }
    }

    public ReleaseSnapshot toSnapshot() {
        return new ReleaseSnapshot(id, projectId, plannedReleaseDate, afterCarePeriod, status, versionNumber, name, ticketIds);
    }
}
