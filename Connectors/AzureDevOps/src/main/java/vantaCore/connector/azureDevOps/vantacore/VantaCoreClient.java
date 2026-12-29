package vantaCore.connector.azureDevOps.vantacore;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.mapping.Ticket;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** VantaCore's public REST API, with a personal access token. */
@Component
public class VantaCoreClient {

    private static final int PAGE_SIZE = 100;
    private static final int MAX_PASSES = 5;

    private final HttpGateway http;
    private final ObjectMapper objectMapper;

    public VantaCoreClient(HttpGateway http, ObjectMapper objectMapper) {
        this.http = http;
        this.objectMapper = objectMapper;
    }

    public VantaCoreProject getProject(MirrorConfig.VantaCore connection, UUID id) {
        return read(get(connection, "/api/project/{id}", id).path("resource"), VantaCoreProject.class);
    }

    /** E-mails of all users, by user id. */
    public Map<UUID, String> getEmails(MirrorConfig.VantaCore connection) {
        Map<UUID, String> emails = new HashMap<>();
        for (JsonNode item : get(connection, "/api/user").path("data")) {
            JsonNode user = item.path("resource");
            emails.put(UUID.fromString(user.path("id").asText()), user.path("email").asText());
        }

        return emails;
    }

    /** The children of a ticket, or the tickets without a parent when parentId is null.
     The pages are ordered by creation time, newest first. A ticket created or deleted meanwhile, or
     several created at the same instant, can move a ticket to a page already read - so the pages are
     read again until every ticket was seen. */
    public Collection<Ticket> getTickets(MirrorConfig.VantaCore connection, UUID projectId, UUID parentId) {
        Map<UUID, Ticket> tickets = new LinkedHashMap<>();
        for (int pass = 1; pass <= MAX_PASSES; pass++) {
            long total = 0;
            for (int page = 0; page == 0 || (long) page * PAGE_SIZE < total; page++) {
                JsonNode response = parentId == null
                    ? get(connection, "/api/project/{project}/ticket?page={page}&limit={limit}", projectId, page, PAGE_SIZE)
                    : get(connection, "/api/project/{project}/ticket?page={page}&limit={limit}&parentId={parent}", projectId, page, PAGE_SIZE, parentId);
                total = response.path("meta").path("total").asLong();
                for (JsonNode item : response.path("data")) {
                    Ticket ticket = read(item.path("resource"), Ticket.class);
                    tickets.put(ticket.id(), ticket);
                }
            }
            if (tickets.size() >= total) {
                return tickets.values();
            }
        }

        throw new IllegalStateException("The tickets of project " + projectId + " keep changing while they are read, try again later");
    }

    private JsonNode get(MirrorConfig.VantaCore connection, String path, Object... variables) {
        return this.http.get("VantaCore", "Bearer " + connection.accessToken().value(), connection.baseUrl().replaceAll("/+$", "") + path, variables);
    }

    private <T> T read(JsonNode node, Class<T> type) {
        try {
            return this.objectMapper.treeToValue(node, type);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unexpected " + type.getSimpleName() + " returned by VantaCore", exception);
        }
    }
}
