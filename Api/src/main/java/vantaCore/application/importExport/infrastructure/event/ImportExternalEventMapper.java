package vantaCore.application.importExport.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.importExport.domain.event.ImportConnectionWasCreated;
import vantaCore.application.importExport.domain.event.ImportHasFailed;
import vantaCore.application.importExport.domain.event.ImportWasFinished;
import vantaCore.application.importExport.domain.event.ImportWasStarted;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Import job lifecycle and connection setup. The imported tickets/comments/attachments raise their
 own regular events, sharing the job id as correlationId. */
@Component
public class ImportExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(ImportConnectionWasCreated.class, "import-connection.created",
                event -> new EventAggregate("import-connection", event.connectionId(), event.projectId()),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("id", event.connectionId());
                    snapshot.put("provider", event.provider());
                    snapshot.put("baseUrl", event.baseUrl());
                    snapshot.put("sourceProject", event.sourceProject());
                    return EventPayload.ofSnapshot(snapshot);
                }),
            ExternalEventMapping.of(ImportWasStarted.class, "import.started",
                event -> new EventAggregate("import-job", event.jobId(), event.projectId()),
                event -> EventPayload.ofData(Map.of("provider", event.provider()))),
            ExternalEventMapping.of(ImportWasFinished.class, "import.finished",
                event -> new EventAggregate("import-job", event.jobId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("createdCount", event.createdCount());
                    data.put("skippedCount", event.skippedCount());
                    data.put("failedCount", event.failedCount());
                    data.put("skippedAttachmentsCount", event.skippedAttachmentsCount());
                    data.put("skippedCommentsCount", event.skippedCommentsCount());
                    return EventPayload.ofData(data);
                }),
            ExternalEventMapping.of(ImportHasFailed.class, "import.failed",
                event -> new EventAggregate("import-job", event.jobId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("createdCount", event.createdCount());
                    data.put("failedCount", event.failedCount());
                    data.put("errorType", event.errorType());
                    return EventPayload.ofData(data);
                })
        );
    }
}
