package vantaCore.connector.azureDevOps;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;

/** GET of a JSON document, for both applications. Redirects aren't followed: Azure DevOps answers a
 bad token with a redirect to its sign-in page, and a token must not travel to another host. */
@Component
public class HttpGateway {

    private final RestClient client;

    public HttpGateway(RestClient.Builder builder) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build());
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = builder.requestFactory(factory).build();
    }

    /** @throws RemoteException when the answer isn't a 200 with JSON */
    public JsonNode get(String application, String authorization, String url, Object... variables) {
        try {
            return this.client.get()
                .uri(url, variables)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .header(HttpHeaders.ACCEPT, "application/json")
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status != 200) {
                        throw new RemoteException(status, application + " " + explain(status));
                    }
                    return response.bodyTo(JsonNode.class);
                });
        } catch (ResourceAccessException exception) {
            throw new RemoteException(0, application + " cannot be reached: " + exception.getMostSpecificCause());
        } catch (RestClientException exception) {
            throw new RemoteException(200, application + " did not answer with JSON");
        }
    }

    private static String explain(int status) {
        return switch (status) {
            // 203 and 302 are how Azure DevOps asks for a sign-in
            case 203, 302, 401 -> "rejected the access token (HTTP " + status + ")";
            case 403 -> "denied access: the owner of the token lacks a permission (HTTP 403)";
            case 404 -> "did not find it (HTTP 404)";
            default -> "answered with HTTP " + status;
        };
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
    }
}
