package vantaCore.application.userSettings.domain.event;

import java.util.Set;
import java.util.UUID;

/** UI preferences (layouts etc.) were saved - which top-level keys, not their content. */
public record UserSettingsWereSaved(UUID userId, Set<String> keys) {

    public UserSettingsWereSaved {
        keys = Set.copyOf(keys);
    }
}
