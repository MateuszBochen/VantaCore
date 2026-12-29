package vantaCore.connector.azureDevOps.vantacore;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway;
import vantaCore.connector.azureDevOps.config.MirrorConfig;

import java.util.UUID;

/** VantaCore's public REST API, with a personal access token. */
@Component
public class VantaCoreClient {

    private final HttpGateway http;
    private final ObjectMapper objectMapper;

    public VantaCoreClient(HttpGateway http, ObjectMapper objectMapper) {
        this.http = http;
        this.objectMapper = objectMapper;
    }

    public VantaCoreProject getProject(MirrorConfig.VantaCore connection, UUID id) {
        String url = connection.baseUrl().replaceAll("/+$", "") + "/api/project/{id}";
        try {
            return this.objectMapper.treeToValue(
                this.http.get("VantaCore", "Bearer " + connection.accessToken().value(), url, id).path("resource"),
                VantaCoreProject.class
            );
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unexpected project returned by VantaCore", exception);
        }
    }
}
