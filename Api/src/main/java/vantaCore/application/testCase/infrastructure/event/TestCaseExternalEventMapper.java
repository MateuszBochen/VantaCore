package vantaCore.application.testCase.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.testCase.domain.TestCaseSnapshot;
import vantaCore.application.testCase.domain.event.TestCaseWasDeleted;
import vantaCore.application.testCase.domain.event.TestCasesWereChanged;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Test cases belong to a ticket and are saved as a whole list - the ticket is the aggregate. */
@Component
public class TestCaseExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(TestCasesWereChanged.class, "ticket.test-cases-changed",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> {
                    Map<String, Object> snapshot = new LinkedHashMap<>();
                    snapshot.put("ticketId", event.ticketId());
                    snapshot.put("testCases", event.testCases().stream().map(TestCaseExternalEventMapper::testCase).toList());

                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("createdIds", event.createdIds());
                    data.put("changedIds", event.changedIds());
                    data.put("deletedIds", event.deletedIds());
                    return new EventPayload(List.of("testCases"), null, snapshot, data);
                }),
            ExternalEventMapping.of(TestCaseWasDeleted.class, "ticket.test-case-deleted",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(Map.of("testCaseId", event.testCaseId())))
        );
    }

    private static Map<String, Object> testCase(TestCaseSnapshot testCase) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", testCase.id().value());
        item.put("title", testCase.title());
        item.put("steps", testCase.steps());
        item.put("expectedResult", testCase.expectedResult());
        item.put("status", testCase.status() != null ? testCase.status().toWireValue() : null);
        item.put("authorId", testCase.authorId());
        item.put("createdAt", testCase.createdAt());
        return item;
    }
}
