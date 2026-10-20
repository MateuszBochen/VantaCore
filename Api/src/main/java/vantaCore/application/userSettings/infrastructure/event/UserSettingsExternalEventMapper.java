package vantaCore.application.userSettings.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.userSettings.domain.event.UserSettingsWereSaved;

import java.util.List;
import java.util.Map;

/** One settings document per user - the user id is the aggregate id. Keys only, not the UI
 preferences themselves. */
@Component
public class UserSettingsExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(UserSettingsWereSaved.class, "user-settings.saved",
                event -> new EventAggregate("user-settings", event.userId(), null),
                event -> EventPayload.ofData(Map.of("keys", event.keys())))
        );
    }
}
