package vantaCore.connector.azureDevOps.vantacore;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.UUID;

/** The settings of a project, as GET /api/project/{id} returns them - only what the mapping needs. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record VantaCoreProject(UUID id, String name, List<Status> statuses, List<IssueType> issueTypes) {

    // A project can be created with nothing but its id.
    public VantaCoreProject {
        statuses = statuses == null ? List.of() : statuses;
        issueTypes = issueTypes == null ? List.of() : issueTypes;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Status(UUID id, String name) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record IssueType(UUID id, String name, List<WorkflowStep> workflow) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WorkflowStep(UUID statusId) {
    }
}
