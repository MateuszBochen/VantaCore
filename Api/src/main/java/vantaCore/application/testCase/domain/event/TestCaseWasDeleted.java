package vantaCore.application.testCase.domain.event;

import java.util.UUID;

public record TestCaseWasDeleted(UUID projectId, UUID ticketId, UUID testCaseId) {
}
