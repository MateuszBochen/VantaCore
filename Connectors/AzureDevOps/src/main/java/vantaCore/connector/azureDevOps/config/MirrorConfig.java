package vantaCore.connector.azureDevOps.config;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The content of mirror.yml, by the names people see in both applications - see mirror.example.yml. */
public record MirrorConfig(VantaCore vantacore, List<Project> projects) {

    public MirrorConfig {
        projects = projects == null ? List.of() : List.copyOf(projects);
    }

    public record VantaCore(String baseUrl, Secret accessToken) {
    }

    /**
     * states: VantaCore status -> Azure DevOps state, for every type that doesn't override it
     * ignoredTypes: issue types that are deliberately not mirrored
     * users: VantaCore e-mail -> Azure DevOps e-mail, only where they differ
     */
    public record Project(
        UUID id,
        Azure azure,
        Map<String, Type> types,
        Set<String> ignoredTypes,
        Map<String, String> states,
        OnDelete onDelete,
        Map<String, String> users
    ) {
        public Project {
            types = types == null ? Map.of() : types;
            ignoredTypes = ignoredTypes == null ? Set.of() : ignoredTypes;
            states = states == null ? Map.of() : states;
            onDelete = onDelete == null ? new OnDelete(null, null) : onDelete;
            users = users == null ? Map.of() : users;
        }
    }

    public record Azure(String organizationUrl, String project, Secret accessToken) {
    }

    /** estimateField: reference name of the field that gets the estimate, none by default */
    public record Type(String workItemType, String estimateField, Map<String, String> states) {
        public Type {
            states = states == null ? Map.of() : states;
        }
    }

    public enum DeleteAction { STATE, DELETE }

    /** What happens to the work item of a deleted ticket: moved to a state, "Removed" by default, or deleted. */
    public record OnDelete(DeleteAction action, String state) {
        public OnDelete {
            action = action == null ? DeleteAction.STATE : action;
            state = state == null ? "Removed" : state;
        }
    }
}
