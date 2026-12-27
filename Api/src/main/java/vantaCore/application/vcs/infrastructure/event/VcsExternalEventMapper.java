package vantaCore.application.vcs.infrastructure.event;

import org.springframework.stereotype.Component;
import vantaCore.application.shared.application.event.envelope.EventAggregate;
import vantaCore.application.shared.application.event.envelope.EventPayload;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapperInterface;
import vantaCore.application.shared.application.event.envelope.ExternalEventMapping;
import vantaCore.application.vcs.domain.event.VcsBranchWasCreated;
import vantaCore.application.vcs.domain.event.VcsCommitWasPushed;
import vantaCore.application.vcs.domain.event.VcsDeploymentWasRecorded;
import vantaCore.application.vcs.domain.event.VcsPullRequestApprovalsWereChanged;
import vantaCore.application.vcs.domain.event.VcsPullRequestWasDeclined;
import vantaCore.application.vcs.domain.event.VcsPullRequestWasMerged;
import vantaCore.application.vcs.domain.event.VcsPullRequestWasOpened;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** VCS activity is about the ticket it mentions, so the ticket is the aggregate; the git details
 go to data. */
@Component
public class VcsExternalEventMapper implements ExternalEventMapperInterface {

    @Override
    public List<ExternalEventMapping<?>> mappings() {
        return List.of(
            ExternalEventMapping.of(VcsBranchWasCreated.class, "vcs.branch-created",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(branch(event.branchName()))),
            ExternalEventMapping.of(VcsCommitWasPushed.class, "vcs.commit-pushed",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(branch(event.branchName()))),
            ExternalEventMapping.of(VcsPullRequestWasOpened.class, "vcs.pull-request-opened",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(pullRequest(event.pullRequestId(), event.title(), event.url()))),
            ExternalEventMapping.of(VcsPullRequestWasMerged.class, "vcs.pull-request-merged",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(pullRequest(event.pullRequestId(), event.title(), event.url()))),
            ExternalEventMapping.of(VcsPullRequestWasDeclined.class, "vcs.pull-request-declined",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> EventPayload.ofData(pullRequest(event.pullRequestId(), event.title(), event.url()))),
            ExternalEventMapping.of(VcsPullRequestApprovalsWereChanged.class, "vcs.pull-request-approvals-changed",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("pullRequestId", event.pullRequestId());
                    data.put("approvingReviewers", event.approvingReviewers());
                    return EventPayload.ofData(data);
                }),
            ExternalEventMapping.of(VcsDeploymentWasRecorded.class, "vcs.deployment-recorded",
                event -> new EventAggregate("ticket", event.ticketId(), event.projectId()),
                event -> {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("environment", event.environment());
                    data.put("status", event.status());
                    data.put("deployedAt", event.deployedAt());
                    return EventPayload.ofData(data);
                })
        );
    }

    // Map.of would reject a null value from the provider payload.
    private static Map<String, Object> branch(String branchName) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("branchName", branchName);
        return data;
    }

    private static Map<String, Object> pullRequest(String pullRequestId, String title, String url) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pullRequestId", pullRequestId);
        data.put("title", title);
        data.put("url", url);
        return data;
    }
}
