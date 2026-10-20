package vantaCore.application.role.domain.event;

import java.util.UUID;

public record RoleWasDeleted(UUID roleId, String name) {
}
