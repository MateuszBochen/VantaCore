package vantaCore.connector.azureDevOps;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;

/** JSON over HTTP, for both applications. Redirects aren't followed: Azure DevOps answers a bad token
 with a redirect to its sign-in page, and a token must not travel to another host. */
@Component
public class HttpGateway {

    private static final Logger log = LoggerFactory.getLogger(HttpGateway.class);
    private static final int MAX_ATTEMPTS = 6;
    private static final Duration MAX_WAIT = Duration.ofMinutes(5);

    private final RestClient client;
    private final ObjectMapper objectMapper;

    public HttpGateway(RestClient.Builder builder, ObjectMapper objectMapper) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build());
        factory.setReadTimeout(Duration.ofSeconds(60));
        this.client = builder.requestFactory(factory).build();
        this.objectMapper = objectMapper;
    }

    /** @throws RemoteException when the answer isn't a 200 with JSON */
    public JsonNode get(String application, String authorization, String url, Object... variables) {
        return send(HttpMethod.GET, application, authorization, null, null, url, variables);
    }

    /** Requests refused with 429 or 503 were not carried out, so they are sent again, when the server
     asks for it. Nothing else is: a request that got no answer may have been carried out.
     @throws RemoteException when the answer isn't a 200 with JSON */
    public JsonNode send(HttpMethod method, String application, String authorization, String contentType, Object body, String url, Object... variables) {
        for (int attempt = 1; ; attempt++) {
            Answer answer = exchange(method, application, authorization, contentType, body, url, variables);
            if (answer.status() == 200) {
                return answer.body();
            }
            if ((answer.status() != 429 && answer.status() != 503) || attempt == MAX_ATTEMPTS) {
                throw new RemoteException(answer.status(), application + " " + explain(answer));
            }
            Duration wait = answer.retryAfter() != null ? answer.retryAfter() : Duration.ofSeconds(1L << (attempt - 1));
            wait = wait.compareTo(MAX_WAIT) > 0 ? MAX_WAIT : wait;
            log.info("{} answered with HTTP {}, trying again in {} s", application, answer.status(), wait.toSeconds());
            sleep(wait);
        }
    }

    private Answer exchange(HttpMethod method, String application, String authorization, String contentType, Object body, String url, Object... variables) {
        try {
            RestClient.RequestBodySpec request = this.client.method(method)
                .uri(url, variables)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .header(HttpHeaders.ACCEPT, "application/json");
            if (body != null) {
                request.header(HttpHeaders.CONTENT_TYPE, contentType).body(this.objectMapper.writeValueAsBytes(body));
            }

            return request.exchange((sent, response) -> {
                int status = response.getStatusCode().value();
                return new Answer(status, readJson(response, status), retryAfter(response));
            });
        } catch (ResourceAccessException exception) {
            throw new RemoteException(0, application + " cannot be reached: " + exception.getMostSpecificCause());
        } catch (RestClientException | IOException exception) {
            throw new RemoteException(200, application + " did not answer with JSON");
        }
    }

    // The body of an error is only a detail, and can be an HTML page.
    private JsonNode readJson(ClientHttpResponse response, int status) throws IOException {
        byte[] bytes = response.getBody().readAllBytes();
        try {
            return this.objectMapper.readTree(bytes);
        } catch (IOException exception) {
            if (status == 200) {
                throw new RestClientException("not JSON");
            }
            return this.objectMapper.createObjectNode();
        }
    }

    private static Duration retryAfter(ClientHttpResponse response) throws IOException {
        String value = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);

        return value != null && value.matches("\\d{1,6}") ? Duration.ofSeconds(Long.parseLong(value)) : null;
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting to send a request again", exception);
        }
    }

    private static String explain(Answer answer) {
        int status = answer.status();
        String detail = answer.body().path("message").asText("");

        return switch (status) {
            // 203 and 302 are how Azure DevOps asks for a sign-in
            case 203, 302, 401 -> "rejected the access token (HTTP " + status + ")";
            case 403 -> "denied access: the owner of the token lacks a permission (HTTP 403)";
            case 404 -> "did not find it (HTTP 404)";
            default -> "answered with HTTP " + status + (detail.isEmpty() ? "" : ": " + detail);
        };
    }

    private record Answer(int status, JsonNode body, Duration retryAfter) {
    }

    public static final class RemoteException extends RuntimeException {
        private final int status;

        RemoteException(int status, String message) {
            super(message);
            this.status = status;
        }

        /** 0 when there was no answer */
        public int status() {
            return this.status;
        }

        /** The request itself was refused, so only the ticket it was about is affected. */
        public boolean concernsOneTicket() {
            return this.status == 400 || this.status == 404 || this.status == 409 || this.status == 412;
        }
    }
}
