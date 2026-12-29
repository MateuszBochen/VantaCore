package vantaCore.connector.azureDevOps.mapping;

import vantaCore.connector.azureDevOps.config.MirrorConfig;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The mapping of one project, checked and by id - events carry ids, and a renamed status keeps its own.
 ignoredTypes: not mirrored on purpose. A type that is in neither came after the check. */
public record ProjectMapping(
    UUID projectId,
    String projectName,
    MirrorConfig.Azure azure,
    Map<UUID, TypeMapping> types,
    Set<UUID> ignoredTypes,
    MirrorConfig.OnDelete onDelete,
    Map<String, String> users
) {

    public Optional<TypeMapping> type(UUID issueTypeId) {
        return Optional.ofNullable(issueTypeId).map(this.types::get);
    }

    /**
     * estimateField: null when the estimate isn't mirrored
     * deletedState: state for the work item of a deleted ticket, unless onDelete says to delete it
     */
    public record TypeMapping(String workItemType, String estimateField, Map<UUID, String> states, String deletedState) {
    }
}
