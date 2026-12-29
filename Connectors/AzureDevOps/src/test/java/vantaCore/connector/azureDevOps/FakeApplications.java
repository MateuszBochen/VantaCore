package vantaCore.connector.azureDevOps;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Both REST APIs, in memory. Azure DevOps as documented: it refuses a state while creating a work item,
 people it doesn't know, a second parent, and too many requests when asked to. */
final class FakeApplications implements AutoCloseable {

    static final UUID PROJECT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    static final UUID STORY = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final UUID EPIC = UUID.fromString("00000000-0000-0000-0000-000000000002");
    static final UUID NEW = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    static final UUID IN_PROGRESS = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

    // "New " with a space: names are compared without the spaces around them
    private static final String VANTACORE_PROJECT = """
        {"id":"x","type":"ProjectResult","resource":{"id":"%s","name":"Shop","prefix":"SH",
          "statuses":[{"id":"%s","name":"New ","color":"#fff","isDone":false},{"id":"%s","name":"In progress","isDone":false},
                      {"id":"00000000-0000-0000-0000-00000000000c","name":"Unused","isDone":false}],
          "issueTypes":[{"id":"%s","name":"Story","workflow":[{"statusId":"%s"},{"statusId":"%s"}]},
                        {"id":"%s","name":"Epic","workflow":[]}]}}
        """.formatted(PROJECT, NEW, IN_PROGRESS, STORY, NEW, IN_PROGRESS, EPIC);
    private static final String WORK_ITEM_TYPES = """
        {"count":2,"value":[
          {"name":"User Story","isDisabled":false,"states":[{"name":"New"},{"name":"Active"},{"name":"Removed"}],
           "fieldInstances":[{"referenceName":"Microsoft.VSTS.Scheduling.StoryPoints"}]},
          {"name":"Old type","isDisabled":true,"states":[]}]}
        """;
    private static final String PARENT = "System.LinkTypes.Hierarchy-Reverse";
    private static final Pattern WORK_ITEM = Pattern.compile("/org/My project/_apis/wit/workitems/(\\d+)");

    static final class WorkItem {
        final Map<String, Object> fields = new LinkedHashMap<>();
        // rel -> id of the other work item
        final List<Map.Entry<String, Long>> relations = new ArrayList<>();
        int rev = 1;

        Long parent() {
            return this.relations.stream().filter(relation -> relation.getKey().equals(PARENT)).map(Map.Entry::getValue).findFirst().orElse(null);
        }
    }

    final ObjectMapper json = new ObjectMapper();
    final Map<UUID, Map<String, Object>> tickets = new LinkedHashMap<>();
    final Map<Long, WorkItem> workItems = new LinkedHashMap<>();
    /** Requests that change work items, in order */
    final List<String> writes = new ArrayList<>();
    /** Statuses to answer the next writes with, instead of carrying them out */
    final Deque<Integer> refusals = new ArrayDeque<>();
    /** Carry the next creation out, but drop the connection instead of answering */
    boolean loseNextAnswer;
    /** Ticket left out of the first pass over the pages */
    UUID hiddenOnce;
    int azureStatus = 200;
    String project = VANTACORE_PROJECT;
    int vantaCoreRequests;
    /** One more user of VantaCore: id and e-mail */
    Map.Entry<UUID, String> newcomer;

    private final HttpServer server;
    private final Set<String> knownPeople = new HashSet<>(Set.of("anna@example.org"));

    FakeApplications() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        this.server.createContext("/vc/", exchange -> handle(exchange, "Bearer vc-secret", this::vantaCore));
        this.server.createContext("/org/", exchange -> handle(exchange,
            "Basic " + Base64.getEncoder().encodeToString(":azure-secret".getBytes(StandardCharsets.UTF_8)), this::azure));
        this.server.start();
    }

    String url() {
        return "http://127.0.0.1:" + this.server.getAddress().getPort();
    }

    UUID ticket(String key, UUID type, UUID status, UUID parent) {
        UUID id = UUID.randomUUID();
        Map<String, Object> ticket = new LinkedHashMap<>();
        ticket.put("id", id);
        ticket.put("key", key);
        ticket.put("projectId", PROJECT);
        ticket.put("issueTypeId", type);
        ticket.put("statusId", status);
        ticket.put("parentId", parent);
        ticket.put("title", key + " it's");
        ticket.put("description", "**" + key + "**");
        ticket.put("priority", 2);
        ticket.put("estimate", 3.0);
        ticket.put("assigneeIds", List.of());
        ticket.put("tags", List.of("x"));
        ticket.put("changedAt", "2026-01-01T10:00:00.123456Z");
        this.tickets.put(id, ticket);

        return id;
    }

    /** The envelope VantaCore publishes for a change of this ticket. */
    String event(String type, UUID ticketId, long sequence) throws IOException {
        Map<String, Object> ticket = this.tickets.get(ticketId);
        boolean deleted = type.equals("ticket.deleted");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("changedFields", List.of());
        payload.put("before", Map.of());
        payload.put("snapshot", deleted ? null : ticket);
        payload.put("data", deleted ? Map.of("key", ticket.get("key")) : Map.of());

        return this.json.writeValueAsString(Map.of(
            "eventId", UUID.randomUUID(), "type", type, "version", 1, "occurredAt", "2026-01-01T10:00:00.5Z", "sequence", sequence,
            "aggregate", Map.of("type", "ticket", "id", ticketId, "projectId", ticket.get("projectId")),
            "actor", Map.of("type", "USER", "userId", ANNA), "correlationId", UUID.randomUUID(), "payload", payload));
    }

    WorkItem workItem(String key) {
        List<WorkItem> found = this.workItems.values().stream().filter(item -> (key + " it's").equals(item.fields.get("System.Title"))).toList();
        if (found.size() != 1) {
            throw new AssertionError(found.size() + " work items of " + key);
        }
        return found.get(0);
    }

    long id(WorkItem item) {
        return this.workItems.entrySet().stream().filter(entry -> entry.getValue() == item).findFirst().orElseThrow().getKey();
    }

    @Override
    public void close() {
        this.server.stop(0);
    }

    private record Answer(int status, String body) {
    }

    private interface Application {
        Answer answer(HttpExchange exchange, String path, Map<String, String> query) throws IOException;
    }

    private void handle(HttpExchange exchange, String authorization, Application application) throws IOException {
        try (exchange) {
            Map<String, String> query = exchange.getRequestURI().getQuery() == null ? Map.of() : Arrays.stream(exchange.getRequestURI().getQuery().split("&"))
                .map(part -> part.split("=", 2)).collect(Collectors.toMap(part -> part[0], part -> URLDecoder.decode(part[1], StandardCharsets.UTF_8)));
            Answer answer = authorization.equals(exchange.getRequestHeaders().getFirst("Authorization"))
                ? application.answer(exchange, exchange.getRequestURI().getPath(), query) : new Answer(401, "<html>");
            if (answer == null) {
                return;
            }
            byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
            if (answer.status() == 429) {
                exchange.getResponseHeaders().add("Retry-After", "0");
            }
            exchange.sendResponseHeaders(answer.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }

    private Answer vantaCore(HttpExchange exchange, String path, Map<String, String> query) throws IOException {
        this.vantaCoreRequests++;
        if (path.equals("/vc/api/project/" + PROJECT)) {
            return new Answer(200, this.project);
        }
        if (path.equals("/vc/api/user")) {
            return new Answer(200, """
                {"meta":{"page":0,"limit":2,"total":2},"data":[{"id":"1","resource":{"id":"%s","email":"Anna@example.com"}},{"id":"2","resource":{"id":"%s","email":"stranger@example.com"}}%s]}
                """.formatted(ANNA, STRANGER, this.newcomer == null ? ""
                : ",{\"id\":\"3\",\"resource\":{\"id\":\"%s\",\"email\":\"%s\"}}".formatted(this.newcomer.getKey(), this.newcomer.getValue())));
        }
        if (!path.equals("/vc/api/project/" + PROJECT + "/ticket")) {
            return new Answer(404, "{}");
        }
        String parent = query.get("parentId");
        List<Map<String, Object>> all = this.tickets.values().stream()
            .filter(ticket -> parent == null ? ticket.get("parentId") == null : parent.equals(String.valueOf(ticket.get("parentId")))).toList();
        int limit = Integer.parseInt(query.get("limit"));
        List<Map<String, Object>> data = new ArrayList<>();
        for (Map<String, Object> ticket : all.stream().skip((long) limit * Integer.parseInt(query.get("page"))).limit(limit).toList()) {
            if (ticket.get("id").equals(this.hiddenOnce)) {
                this.hiddenOnce = null;
                continue;
            }
            Map<String, Object> resource = new LinkedHashMap<>(ticket);
            resource.put("childCount", this.tickets.values().stream().filter(child -> ticket.get("id").equals(child.get("parentId"))).count());
            data.add(Map.of("id", ticket.get("id"), "resource", resource));
        }
        return new Answer(200, this.json.writeValueAsString(Map.of("meta", Map.of("page", 0, "limit", limit, "total", all.size()), "data", data)));
    }

    private Answer azure(HttpExchange exchange, String path, Map<String, String> query) throws IOException {
        String method = exchange.getRequestMethod();
        if (path.equals("/org/My project/_apis/wit/workitemtypes")) {
            return new Answer(this.azureStatus, WORK_ITEM_TYPES);
        }
        if (path.equals("/org/My project/_apis/wit/wiql")) {
            String wiql = this.json.readTree(exchange.getRequestBody()).path("query").asText();
            Matcher title = Pattern.compile("\\[System.Title] = '((?:[^']|'')*)'").matcher(wiql);
            if (!title.find()) {
                return new Answer(400, "{\"message\":\"bad query\"}");
            }
            String wanted = title.group(1).replace("''", "'");
            return new Answer(200, this.json.writeValueAsString(Map.of("workItems", this.workItems.entrySet().stream()
                .filter(entry -> wanted.equals(entry.getValue().fields.get("System.Title"))).map(entry -> Map.of("id", entry.getKey())).toList())));
        }
        Matcher existing = WORK_ITEM.matcher(path);
        if (existing.matches()) {
            WorkItem item = this.workItems.get(Long.parseLong(existing.group(1)));
            if (item == null) {
                return new Answer(404, "{}");
            }
            if (method.equals("DELETE")) {
                this.writes.add("DELETE");
                this.workItems.remove(Long.parseLong(existing.group(1)));
                return new Answer(200, "{}");
            }
            return method.equals("GET") ? describe(item) : write(exchange, item, false);
        }
        if (path.equals("/org/My project/_apis/wit/workitems/$User Story") && method.equals("POST")) {
            WorkItem item = new WorkItem();
            item.fields.put("System.WorkItemType", "User Story");
            item.fields.put("System.State", "New");
            return write(exchange, item, true);
        }
        return new Answer(404, "{}");
    }

    private Answer write(HttpExchange exchange, WorkItem item, boolean creation) throws IOException {
        JsonNode patch = this.json.readTree(exchange.getRequestBody());
        this.writes.add(exchange.getRequestMethod() + " " + patch);
        if (!"application/json-patch+json".equals(exchange.getRequestHeaders().getFirst("Content-Type"))) {
            return new Answer(415, "{}");
        }
        if (!this.refusals.isEmpty()) {
            return new Answer(this.refusals.poll(), "{\"message\":\"refused\"}");
        }
        for (JsonNode operation : patch) {
            String path = operation.path("path").asText();
            String op = operation.path("op").asText();
            String value = operation.path("value").asText();
            if (path.equals("/fields/System.State") && creation) {
                return new Answer(400, "{\"message\":\"The field 'State' contains the value that is not in the list of supported values\"}");
            }
            if (path.equals("/fields/System.AssignedTo") && !value.isEmpty() && !this.knownPeople.contains(value)) {
                return new Answer(400, "{\"message\":\"The identity value '" + value + "' is an unknown identity.\"}");
            }
            if (op.equals("test") && operation.path("value").asInt() != item.rev) {
                return new Answer(412, "{}");
            }
        }
        for (JsonNode operation : patch) {
            String path = operation.path("path").asText();
            if (path.startsWith("/fields/")) {
                JsonNode value = operation.path("value");
                item.fields.put(path.substring(8), value.isNumber() ? value.numberValue() : value.asText());
            } else if (path.equals("/relations/-")) {
                if (item.parent() != null) {
                    return new Answer(400, "{\"message\":\"a work item can have only one parent\"}");
                }
                String url = operation.path("value").path("url").asText();
                item.relations.add(Map.entry(operation.path("value").path("rel").asText(), Long.parseLong(url.substring(url.lastIndexOf('/') + 1))));
            } else if (path.startsWith("/relations/")) {
                item.relations.remove(Integer.parseInt(path.substring(11)));
            }
        }
        item.rev++;
        if (creation) {
            this.workItems.put(100L + this.workItems.size(), item);
            if (this.loseNextAnswer) {
                this.loseNextAnswer = false;
                return null;
            }
        }
        return describe(item);
    }

    private Answer describe(WorkItem item) throws IOException {
        return new Answer(200, this.json.writeValueAsString(Map.of("id", id(item), "rev", item.rev, "fields", item.fields, "relations",
            item.relations.stream().map(relation -> Map.of("rel", relation.getKey(), "url", url() + "/org/_apis/wit/workItems/" + relation.getValue())).toList())));
    }
}
