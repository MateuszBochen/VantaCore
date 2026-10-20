package vantaCore.application.user.domain.event;

import java.util.List;
import java.util.UUID;

/** Profile/e-mail edit that changed something - changedFields: email, firstName, lastName. */
public record UserWasChanged(UUID userId, String email, String firstName, String lastName, List<String> changedFields) {

    public UserWasChanged {
        changedFields = List.copyOf(changedFields);
    }
}
