package vantaCore.connector.azureDevOps.mapping;

import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway.RemoteException;
import vantaCore.connector.azureDevOps.azure.AzureDevOpsClient;
import vantaCore.connector.azureDevOps.azure.AzureDevOpsClient.WorkItemType;
import vantaCore.connector.azureDevOps.config.InvalidMirrorConfigException;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.config.MirrorConfig.DeleteAction;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreClient;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreProject;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreProject.IssueType;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreProject.Status;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Turns the names of the configuration into ids, checking each of them against both applications.
 A type or a status without a mapping is an error too: its tickets would silently not be mirrored. */
@Component
public class MappingResolver {

    private final VantaCoreClient vantaCore;
    private final AzureDevOpsClient azureDevOps;

    public MappingResolver(VantaCoreClient vantaCore, AzureDevOpsClient azureDevOps) {
        this.vantaCore = vantaCore;
        this.azureDevOps = azureDevOps;
    }

    public List<ProjectMapping> resolve(MirrorConfig config) {
        List<String> problems = new ArrayList<>();
        List<ProjectMapping> mappings = new ArrayList<>();
        for (MirrorConfig.Project project : config.projects()) {
            VantaCoreProject source = null;
            Map<String, WorkItemType> target = null;
            try {
                source = this.vantaCore.getProject(config.vantacore(), project.id());
            } catch (RemoteException exception) {
                problems.add("project " + project.id() + ": " + exception.getMessage());
            }
            try {
                target = this.azureDevOps.getWorkItemTypes(project.azure());
            } catch (RemoteException exception) {
                problems.add("Azure DevOps project \"" + project.azure().project() + "\": " + exception.getMessage());
            }
            if (source != null && target != null) {
                mappings.add(new Resolution(project, source, target, problems).resolve());
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidMirrorConfigException(problems);
        }

        return mappings;
    }

    /** Checks one project again, after its settings changed.
     @throws RemoteException              when one of the applications cannot be used, which says nothing about the mapping
     @throws InvalidMirrorConfigException when the mapping no longer fits */
    public ProjectMapping resolve(MirrorConfig config, UUID projectId) {
        MirrorConfig.Project project = config.projects().stream().filter(candidate -> candidate.id().equals(projectId)).findFirst().orElseThrow();
        List<String> problems = new ArrayList<>();
        VantaCoreProject source = this.vantaCore.getProject(config.vantacore(), projectId);
        ProjectMapping mapping = new Resolution(project, source, this.azureDevOps.getWorkItemTypes(project.azure()), problems).resolve();
        if (!problems.isEmpty()) {
            throw new InvalidMirrorConfigException(problems);
        }

        return mapping;
    }

    private static final class Resolution {

        private final MirrorConfig.Project config;
        private final VantaCoreProject source;
        private final Map<String, WorkItemType> target;
        private final List<String> problems;

        private Resolution(MirrorConfig.Project config, VantaCoreProject source, Map<String, WorkItemType> target, List<String> problems) {
            this.config = config;
            this.source = source;
            this.target = target;
            this.problems = problems;
        }

        private ProjectMapping resolve() {
            Set<String> typeNames = this.source.issueTypes().stream().map(type -> normalize(type.name())).collect(Collectors.toSet());
            Set<String> statusNames = this.source.statuses().stream().map(status -> normalize(status.name())).collect(Collectors.toSet());
            requireKnown("issue type", this.config.types().keySet(), typeNames);
            requireKnown("issue type", this.config.ignoredTypes(), typeNames);
            requireKnown("status", this.config.states().keySet(), statusNames);
            this.config.types().values().forEach(type -> requireKnown("status", type.states().keySet(), statusNames));

            Map<String, MirrorConfig.Type> types = normalizeKeys(this.config.types());
            Set<String> ignored = this.config.ignoredTypes().stream().map(Resolution::normalize).collect(Collectors.toSet());
            Map<UUID, ProjectMapping.TypeMapping> resolved = new HashMap<>();
            Set<UUID> ignoredIds = new HashSet<>();
            for (IssueType issueType : this.source.issueTypes()) {
                String name = normalize(issueType.name());
                MirrorConfig.Type type = types.get(name);
                if (type != null) {
                    resolveType(issueType, type, resolved);
                } else if (ignored.contains(name)) {
                    ignoredIds.add(issueType.id());
                } else {
                    problem("the issue type \"" + name + "\" is neither in types nor in ignoredTypes");
                }
            }

            return new ProjectMapping(
                this.source.id(), this.source.name(), this.config.azure(), Map.copyOf(resolved), Set.copyOf(ignoredIds),
                this.config.onDelete(), normalizeEmails(this.config.users())
            );
        }

        private void resolveType(IssueType issueType, MirrorConfig.Type type, Map<UUID, ProjectMapping.TypeMapping> resolved) {
            WorkItemType workItemType = this.target.get(type.workItemType());
            if (workItemType == null) {
                problem("Azure DevOps has no work item type \"" + type.workItemType() + "\", it has " + quote(this.target.keySet()));
                return;
            }
            String estimateField = type.estimateField();
            if (estimateField != null && !workItemType.fields().contains(estimateField)) {
                problem("the work item type \"" + type.workItemType() + "\" has no field \"" + estimateField + "\"");
            }
            String deletedState = type.deletedState() == null ? this.config.onDelete().state() : type.deletedState();
            if (this.config.onDelete().action() == DeleteAction.STATE) {
                requireState(type.workItemType(), workItemType, deletedState, "deleted tickets");
            }

            Map<String, String> states = normalizeKeys(this.config.states());
            states.putAll(normalizeKeys(type.states()));
            Map<UUID, String> resolvedStates = new HashMap<>();
            for (Status status : statusesOf(issueType)) {
                String name = normalize(status.name());
                String state = states.get(name);
                if (state == null) {
                    problem("the status \"" + name + "\" of the issue type \"" + normalize(issueType.name()) + "\" has no state");
                } else {
                    requireState(type.workItemType(), workItemType, state, "the status \"" + name + "\"");
                    resolvedStates.put(status.id(), state);
                }
            }
            resolved.put(issueType.id(), new ProjectMapping.TypeMapping(type.workItemType(), estimateField, Map.copyOf(resolvedStates), deletedState));
        }

        // A type without a workflow can use every status of the project.
        private List<Status> statusesOf(IssueType issueType) {
            if (issueType.workflow() == null || issueType.workflow().isEmpty()) {
                return this.source.statuses();
            }
            Set<UUID> ids = issueType.workflow().stream().map(VantaCoreProject.WorkflowStep::statusId).collect(Collectors.toSet());

            return this.source.statuses().stream().filter(status -> ids.contains(status.id())).toList();
        }

        private void requireState(String name, WorkItemType workItemType, String state, String usedBy) {
            if (!workItemType.states().contains(state)) {
                problem("the work item type \"" + name + "\" has no state \"" + state + "\" (used by " + usedBy + "), it has " + quote(workItemType.states()));
            }
        }

        private void requireKnown(String kind, Collection<String> names, Set<String> known) {
            for (String name : names) {
                if (!known.contains(normalize(name))) {
                    problem("VantaCore has no " + kind + " \"" + name + "\"");
                }
            }
        }

        private void problem(String message) {
            String problem = "project \"" + this.source.name() + "\": " + message;
            if (!this.problems.contains(problem)) {
                this.problems.add(problem);
            }
        }

        private static <V> Map<String, V> normalizeKeys(Map<String, V> map) {
            Map<String, V> normalized = new LinkedHashMap<>();
            map.forEach((key, value) -> normalized.put(normalize(key), value));

            return normalized;
        }

        private static Map<String, String> normalizeEmails(Map<String, String> users) {
            Map<String, String> normalized = new HashMap<>();
            users.forEach((from, to) -> normalized.put(from.strip().toLowerCase(Locale.ROOT), to));

            return normalized;
        }

        // VantaCore keeps the spaces typed around a name, where nobody sees them.
        private static String normalize(String name) {
            return name == null ? "" : name.strip();
        }

        private static String quote(Collection<String> names) {
            return names.stream().map(name -> '"' + name + '"').collect(Collectors.joining(", "));
        }
    }
}
