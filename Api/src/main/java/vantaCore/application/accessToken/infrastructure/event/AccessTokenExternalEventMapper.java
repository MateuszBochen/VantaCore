package vantaCore.application.accessToken.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.accessToken.domain.event.AccessTokenWasCreated;
import vantaCore.application.accessToken.domain.event.AccessTokenWasRevoked;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Never the token or its hash - only the prefix a user recognizes a token by. */
@Component
public class AccessTokenExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(AccessTokenWasCreated.class, "access-token.created",
                event -> new EventAggregate("access-token", event.tokenId(), null),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("id", event.tokenId());
                    snapshot.put("userId", event.userId());
                    snapshot.put("name", event.name());
                    snapshot.put("tokenPrefix", event.tokenPrefix());
                    snapshot.put("scopes", event.scopes());
                    snapshot.put("expiresAt", event.expiresAt());
                    return EventPayload.ofSnapshot(snapshot);
                }),
            ExternalEventMapping.of(AccessTokenWasRevoked.class, "access-token.revoked",
                event -> new EventAggregate("access-token", event.tokenId(), null),
                event -> EventPayload.ofData(Map.of("userId", event.userId())))
        );
    }
}
