package vantaCore.application.vcs.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A deployment (Azure DevOps release) inferred to include the ticket. status: DeploymentStatus name. */
public record VcsDeploymentWasRecorded(UUID projectId, UUID ticketId, String environment, String status, Instant deployedAt) {
}
