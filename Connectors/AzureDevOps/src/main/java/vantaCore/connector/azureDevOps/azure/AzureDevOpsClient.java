package vantaCore.connector.azureDevOps.azure;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway;
import vantaCore.connector.azureDevOps.config.MirrorConfig;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Azure DevOps REST API. A personal access token goes in HTTP Basic with an empty user name. */
@Component
public class AzureDevOpsClient {

    private static final String API_VERSION = "7.0";

    private final HttpGateway http;

    public AzureDevOpsClient(HttpGateway http) {
        this.http = http;
    }

    /** The enabled work item types of the project, by name. */
    public Map<String, WorkItemType> getWorkItemTypes(MirrorConfig.Azure connection) {
        String credentials = Base64.getEncoder().encodeToString((":" + connection.accessToken().value()).getBytes(StandardCharsets.UTF_8));
        JsonNode response = this.http.get(
            "Azure DevOps",
            "Basic " + credentials,
            connection.organizationUrl().replaceAll("/+$", "") + "/{project}/_apis/wit/workitemtypes?api-version=" + API_VERSION,
            connection.project()
        );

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

    private static Set<String> names(JsonNode items, String property) {
        Set<String> names = new LinkedHashSet<>();
        items.forEach(item -> names.add(item.path(property).asText()));

        return names;
    }

    /** fields: by reference name, e.g. Microsoft.VSTS.Scheduling.StoryPoints */
    public record WorkItemType(Set<String> states, Set<String> fields) {
    }
}
