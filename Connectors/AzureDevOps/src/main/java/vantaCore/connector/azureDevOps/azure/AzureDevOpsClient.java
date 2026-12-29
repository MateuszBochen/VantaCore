package vantaCore.connector.azureDevOps.azure;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway;
import vantaCore.connector.azureDevOps.config.MirrorConfig;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Azure DevOps REST API. A personal access token goes in HTTP Basic with an empty user name. */
@Component
public class AzureDevOpsClient {

    private static final String API_VERSION = "api-version=7.0";
    private static final String JSON_PATCH = "application/json-patch+json";
    // The link from a child to its parent
    private static final String PARENT = "System.LinkTypes.Hierarchy-Reverse";

    private final HttpGateway http;

    public AzureDevOpsClient(HttpGateway http) {
        this.http = http;
    }

    /** The enabled work item types of the project, by name. */
    public Map<String, WorkItemType> getWorkItemTypes(MirrorConfig.Azure connection) {
        JsonNode response = send(connection, HttpMethod.GET, null, null, "/_apis/wit/workitemtypes?" + API_VERSION);

        Map<String, WorkItemType> types = new LinkedHashMap<>();
        for (JsonNode type : response.path("value")) {
            if (!type.path("isDisabled").asBoolean(false)) {
                Set<String> fields = names(type.path("fields"), "referenceName");
                fields.addAll(names(type.path("fieldInstances"), "referenceName"));
                types.put(type.path("name").asText(), new WorkItemType(names(type.path("states"), "name"), fields));
            }
        }

        return types;
    }

    /** parentId: null for none */
    public WorkItem createWorkItem(MirrorConfig.Azure connection, String type, Map<String, Object> fields, Long parentId) {
        List<Map<String, Object>> patch = setFields(fields);
        if (parentId != null) {
            patch.add(addParent(connection, parentId));
        }

        return toWorkItem(send(connection, HttpMethod.POST, JSON_PATCH, patch, "/_apis/wit/workitems/${type}?" + API_VERSION, type));
    }

    public WorkItem updateFields(MirrorConfig.Azure connection, long id, Map<String, Object> fields) {
        return update(connection, id, setFields(fields));
    }

    /** Moves it to the recycle bin of the project. */
    public void deleteWorkItem(MirrorConfig.Azure connection, long id) {
        send(connection, HttpMethod.DELETE, null, null, "/_apis/wit/workitems/{id}?" + API_VERSION, id);
    }

    /** Sets the fields and the parent, null for none. */
    public WorkItem updateWorkItem(MirrorConfig.Azure connection, long id, Map<String, Object> fields, Long parentId) {
        JsonNode current = send(connection, HttpMethod.GET, null, null, "/_apis/wit/workitems/{id}?$expand=relations&" + API_VERSION, id);
        List<Map<String, Object>> patch = setFields(fields);

        int index = -1;
        Long currentParentId = null;
        JsonNode relations = current.path("relations");
        for (int i = 0; i < relations.size(); i++) {
            if (PARENT.equals(relations.get(i).path("rel").asText())) {
                index = i;
                String url = relations.get(i).path("url").asText();
                currentParentId = Long.valueOf(url.substring(url.lastIndexOf('/') + 1));
            }
        }
        if (index >= 0 && !currentParentId.equals(parentId)) {
            // the index is only right for the revision it was read from
            patch.add(0, Map.of("op", "test", "path", "/rev", "value", current.path("rev").asInt()));
            patch.add(Map.of("op", "remove", "path", "/relations/" + index));
        }
        if (parentId != null && !parentId.equals(currentParentId)) {
            patch.add(addParent(connection, parentId));
        }

        return patch.isEmpty() ? toWorkItem(current) : update(connection, id, patch);
    }

    /** The work items of this type and title created since then, oldest first. */
    public List<Long> findCreated(MirrorConfig.Azure connection, String type, String title, Instant since) {
        String query = "SELECT [System.Id] FROM WorkItems WHERE [System.TeamProject] = @project AND [System.WorkItemType] = '%s' AND [System.Title] = '%s' AND [System.CreatedDate] >= '%s' ORDER BY [System.Id]"
            .formatted(quote(type), quote(title), since.truncatedTo(ChronoUnit.SECONDS));
        JsonNode response = send(connection, HttpMethod.POST, "application/json", Map.of("query", query), "/_apis/wit/wiql?timePrecision=true&" + API_VERSION);

        List<Long> ids = new ArrayList<>();
        response.path("workItems").forEach(item -> ids.add(item.path("id").asLong()));

        return ids;
    }

    private WorkItem update(MirrorConfig.Azure connection, long id, List<Map<String, Object>> patch) {
        return toWorkItem(send(connection, HttpMethod.PATCH, JSON_PATCH, patch, "/_apis/wit/workitems/{id}?" + API_VERSION, id));
    }

    private JsonNode send(MirrorConfig.Azure connection, HttpMethod method, String contentType, Object body, String path, Object... variables) {
        String credentials = Base64.getEncoder().encodeToString((":" + connection.accessToken().value()).getBytes(StandardCharsets.UTF_8));
        List<Object> all = new ArrayList<>(List.of(connection.project()));
        all.addAll(List.of(variables));

        return this.http.send(method, "Azure DevOps", "Basic " + credentials, contentType, body, organizationUrl(connection) + "/{project}" + path, all.toArray());
    }

    private static List<Map<String, Object>> setFields(Map<String, Object> fields) {
        List<Map<String, Object>> patch = new ArrayList<>();
        fields.forEach((name, value) -> patch.add(Map.of("op", "add", "path", "/fields/" + name, "value", value)));

        return patch;
    }

    private static Map<String, Object> addParent(MirrorConfig.Azure connection, long parentId) {
        return Map.of("op", "add", "path", "/relations/-", "value",
            Map.of("rel", PARENT, "url", organizationUrl(connection) + "/_apis/wit/workItems/" + parentId));
    }

    private static WorkItem toWorkItem(JsonNode response) {
        return new WorkItem(response.path("id").asLong(), response.path("fields").path("System.State").asText());
    }

    private static String organizationUrl(MirrorConfig.Azure connection) {
        return connection.organizationUrl().replaceAll("/+$", "");
    }

    private static String quote(String value) {
        return value.replace("'", "''");
    }

    private static Set<String> names(JsonNode items, String property) {
        Set<String> names = new LinkedHashSet<>();
        items.forEach(item -> names.add(item.path(property).asText()));

        return names;
    }

    /** fields: by reference name, e.g. Microsoft.VSTS.Scheduling.StoryPoints */
    public record WorkItemType(Set<String> states, Set<String> fields) {
    }

    public record WorkItem(long id, String state) {
    }
}
