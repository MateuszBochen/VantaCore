package vantaCore.application.release.domain.event;

import vantaCore.application.release.domain.ReleaseSnapshot;

public record ReleaseWasCreated(ReleaseSnapshot release) {
}
