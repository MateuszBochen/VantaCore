package vantaCore.application.testCase.domain.event;

import vantaCore.application.testCase.domain.TestCaseSnapshot;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A ticket's test case list was saved (full replace) and something actually changed. testCases is
 the whole list after the save; the id sets say what happened to which. */
public record TestCasesWereChanged(
    UUID projectId,
    UUID ticketId,
    List<TestCaseSnapshot> testCases,
    Set<UUID> createdIds,
    Set<UUID> changedIds,
    Set<UUID> deletedIds
) {

    public TestCasesWereChanged {
        testCases = List.copyOf(testCases);
        createdIds = Set.copyOf(createdIds);
        changedIds = Set.copyOf(changedIds);
        deletedIds = Set.copyOf(deletedIds);
    }
}
