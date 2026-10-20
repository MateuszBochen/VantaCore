package vantaCore.application.file.domain.event;

import vantaCore.application.file.domain.FileSnapshot;

import java.util.UUID;

/** Any stored file - which kind is in file.ownerType (ticket/sub-project/platform-doc attachment,
 editor image, user avatar). projectId: the owning project for attachments, null for editor images
 and avatars. */
public record FileWasUploaded(FileSnapshot file, UUID projectId) {
}
