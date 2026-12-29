package vantaCore.connector.azureDevOps.mapping;

import vantaCore.connector.azureDevOps.config.MirrorConfig;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The mapping of one project, checked and by id - events carry ids, and a renamed status keeps its own.
 types: only the mirrored ones, the others are ignored on purpose. */
public record ProjectMapping(
    UUID projectId,
    String projectName,
    MirrorConfig.Azure azure,
    Map<UUID, TypeMapping> types,
    MirrorConfig.OnDelete onDelete,
    Map<String, String> users
) {

    public Optional<TypeMapping> type(UUID issueTypeId) {
        return Optional.ofNullable(this.types.get(issueTypeId));
    }

    /** estimateField: null when the estimate isn't mirrored */
    public record TypeMapping(String workItemType, String estimateField, Map<UUID, String> states) {
    }
}
