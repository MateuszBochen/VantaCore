package vantaCore.application.accessToken.domain.event;

import java.util.UUID;

public record AccessTokenWasRevoked(UUID tokenId, UUID userId) {
}
