package vantaCore.application.file.domain.event;

import vantaCore.application.file.domain.FileSnapshot;

import java.util.UUID;

/** See FileWasUploaded - also raised for a user's previous avatar replaced by a new upload. */
public record FileWasDeleted(FileSnapshot file, UUID projectId) {
}
