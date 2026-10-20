package vantaCore.application.subProject.domain.event;

import java.util.UUID;

/** versionId: the new DEPLOYED version created by the deploy. */
public record SubProjectWasDeployed(UUID subProjectId, UUID projectId, UUID versionId, String name) {
}
