package vantaCore.application.sso.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.sso.domain.event.SsoProviderWasConfigured;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One config per provider, no id of its own - the aggregate id is derived from the provider name
 so it's stable across saves. Never the client secret. */
@Component
public class SsoExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(SsoProviderWasConfigured.class, "sso-provider.configured",
                event -> new EventAggregate("sso-provider", UUID.nameUUIDFromBytes(("sso-provider:" + event.provider()).getBytes()), null),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("provider", event.provider());
                    snapshot.put("enabled", event.enabled());
                    snapshot.put("displayName", event.displayName());
                    snapshot.put("clientId", event.clientId());
                    snapshot.put("tenantId", event.tenantId());
                    snapshot.put("issuerUrl", event.issuerUrl());
                    snapshot.put("autoProvisionUsers", event.autoProvisionUsers());
                    snapshot.put("clientSecretSet", event.clientSecretSet());
                    return EventPayload.ofSnapshot(snapshot);
                })
        );
    }
}
