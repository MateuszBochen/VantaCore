package vantaCore.application.file.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.file.domain.FileSnapshot;
import vantaCore.application.file.domain.event.FileWasDeleted;
import vantaCore.application.file.domain.event.FileWasUploaded;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Metadata only - never the content, and not the storage key (an internal path). Consumers filter
 by snapshot.ownerType (TICKET_ATTACHMENT, SUB_PROJECT_ATTACHMENT, PLATFORM_DOCUMENTATION_ATTACHMENT,
 EDITOR_IMAGE, USER_AVATAR). */
@Component
public class FileExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(FileWasUploaded.class, "file.uploaded",
                event -> new EventAggregate("file", event.file().id().value(), event.projectId()),
                event -> EventPayload.ofSnapshot(snapshot(event.file()))),
            ExternalEventMapping.of(FileWasDeleted.class, "file.deleted",
                event -> new EventAggregate("file", event.file().id().value(), event.projectId()),
                event -> EventPayload.ofSnapshot(snapshot(event.file())))
        );
    }

    private static Map<String, Object> snapshot(FileSnapshot file) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("id", file.id().value());
        snapshot.put("ownerType", file.ownerType() != null ? file.ownerType().name() : null);
        snapshot.put("ownerId", file.ownerId());
        snapshot.put("originalFilename", file.originalFilename());
        snapshot.put("contentType", file.contentType());
        snapshot.put("sizeBytes", file.sizeBytes());
        snapshot.put("uploadedByUserId", file.uploadedByUserId());
        snapshot.put("uploadedAt", file.uploadedAt());
        return snapshot;
    }
}
