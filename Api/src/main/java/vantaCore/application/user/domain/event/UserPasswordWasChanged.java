package vantaCore.application.user.domain.event;

import java.util.UUID;

/** Only who - never the password or its hash. */
public record UserPasswordWasChanged(UUID userId) {
}
