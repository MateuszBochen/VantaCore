package vantaCore.application.webhook.appliaction.query.createWebhookSubscription;

import org.springframework.stereotype.Component;
import vantaCore.application.webhook.domain.event.WebhookSubscriptionWasCreated;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.project.domain.repository.ProjectAggregateRepositoryInterface;
import vantaCore.application.project.domain.vo.ProjectId;
import vantaCore.application.shared.application.exception.ProjectNotFoundException;
import vantaCore.application.shared.application.query.Item;
import vantaCore.application.shared.application.query.QueryHandlerInterface;
import vantaCore.application.shared.application.security.CurrentUserProviderInterface;
import vantaCore.application.shared.infrastructure.security.SecretGenerator;
import vantaCore.application.webhook.appliaction.dto.WebhookSubscriptionRequest;
import vantaCore.application.webhook.domain.WebhookSubscriptionAggregate;
import vantaCore.application.webhook.domain.repository.WebhookSubscriptionRepositoryInterface;
import vantaCore.application.webhook.domain.vo.WebhookSubscriptionId;
import vantaCore.application.webhook.domain.vo.WebhookTargetType;

import java.time.Instant;
import java.util.UUID;

@Component
final public class CreateWebhookSubscriptionQueryHandler
    implements QueryHandlerInterface<CreateWebhookSubscriptionQuery, Item<WebhookSubscriptionResult>> {

    private final ProjectAggregateRepositoryInterface projectRepository;
    private final WebhookSubscriptionRepositoryInterface subscriptionRepository;
    private final CurrentUserProviderInterface currentUserProvider;
    private final SecretGenerator secretGenerator;
    private final EventBusInterface eventBus;

    public CreateWebhookSubscriptionQueryHandler(
        ProjectAggregateRepositoryInterface projectRepository,
        WebhookSubscriptionRepositoryInterface subscriptionRepository,
        CurrentUserProviderInterface currentUserProvider,
        SecretGenerator secretGenerator,
        EventBusInterface eventBus
    ) {
        this.projectRepository = projectRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.currentUserProvider = currentUserProvider;
        this.secretGenerator = secretGenerator;
        this.eventBus = eventBus;
    }

    @Override
    public Item<WebhookSubscriptionResult> handle(CreateWebhookSubscriptionQuery query) {
        ProjectId projectId = new ProjectId(query.getProjectId());
        this.projectRepository.findById(projectId).orElseThrow(ProjectNotFoundException::new);

        WebhookSubscriptionRequest request = query.getWebhookSubscriptionRequest();
        WebhookSubscriptionId subscriptionId = new WebhookSubscriptionId(UUID.randomUUID());

        // Only GENERIC signs its payload (X-VantaCore-Signature) - SLACK/TEAMS/DISCORD have no
        // credential of their own at all, per the sub-project's explicit no-credential-storage
        // constraint (the provider's own incoming-webhook URL is already its own secret).
        String secret = request.getTargetType() == WebhookTargetType.GENERIC ? this.secretGenerator.generate() : null;

        WebhookSubscriptionAggregate subscription = WebhookSubscriptionAggregate.newSubscription(
            subscriptionId,
            projectId.value(),
            request.getEventTypes(),
            request.getTargetType(),
            request.getTargetUrl(),
            secret,
            true,
            this.currentUserProvider.getCurrentUserId().value(),
            Instant.now()
        );

        this.subscriptionRepository.save(subscription);

        this.eventBus.dispatch(new WebhookSubscriptionWasCreated(
            subscriptionId.value(), projectId.value(), request.getEventTypes().stream().map(Enum::name).collect(java.util.stream.Collectors.toSet()),
            request.getTargetType().name(), hostOf(request.getTargetUrl()), true
        ));

        WebhookSubscriptionResult result = new WebhookSubscriptionResult(
            subscriptionId.value(), request.getEventTypes(), request.getTargetType(), request.getTargetUrl(), true, secret
        );

        return Item.fromPayload(subscriptionId.toString(), result);
    }

    // Host only - the full URL can itself be the credential (Slack/Teams/Discord incoming webhooks).
    private static String hostOf(String url) {
        try {
            return url == null ? null : java.net.URI.create(url).getHost();
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
