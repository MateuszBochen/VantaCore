package vantaCore.application.vcs.domain.event;

import java.util.Set;
import java.util.UUID;

/** A PR mentioning the ticket gained or lost an approval - approvingReviewers is the whole set after
 the change (provider-side reviewer ids). */
public record VcsPullRequestApprovalsWereChanged(UUID projectId, UUID ticketId, String pullRequestId, Set<String> approvingReviewers) {

    public VcsPullRequestApprovalsWereChanged {
        approvingReviewers = Set.copyOf(approvingReviewers);
    }
}
