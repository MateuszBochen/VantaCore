package vantaCore.application.webhook.appliaction.command.updateWebhookSubscription;

import org.springframework.stereotype.Component;
import vantaCore.application.webhook.domain.event.WebhookSubscriptionWasChanged;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.shared.application.exception.WebhookSubscriptionNotFoundException;
import vantaCore.application.webhook.appliaction.dto.UpdateWebhookSubscriptionRequest;
import vantaCore.application.webhook.domain.WebhookSubscriptionAggregate;
import vantaCore.application.webhook.domain.WebhookSubscriptionSnapshot;
import vantaCore.application.webhook.domain.repository.WebhookSubscriptionRepositoryInterface;
import vantaCore.application.webhook.domain.vo.WebhookSubscriptionId;

@Component
final public class UpdateWebhookSubscriptionCommandHandler implements CommandHandlerInterface<UpdateWebhookSubscriptionCommand> {

    private final WebhookSubscriptionRepositoryInterface subscriptionRepository;
    private final EventBusInterface eventBus;

    public UpdateWebhookSubscriptionCommandHandler(WebhookSubscriptionRepositoryInterface subscriptionRepository, EventBusInterface eventBus) {
        this.subscriptionRepository = subscriptionRepository;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(UpdateWebhookSubscriptionCommand command) {
        WebhookSubscriptionId subscriptionId = new WebhookSubscriptionId(command.getSubscriptionId());

        WebhookSubscriptionSnapshot snapshot = this.subscriptionRepository.findById(subscriptionId)
            .orElseThrow(WebhookSubscriptionNotFoundException::new);

        if (!snapshot.projectId().equals(command.getProjectId())) {
            throw new WebhookSubscriptionNotFoundException();
        }

        UpdateWebhookSubscriptionRequest request = command.getUpdateWebhookSubscriptionRequest();

        WebhookSubscriptionAggregate subscription = WebhookSubscriptionAggregate.newSubscription(
            snapshot.id(), snapshot.projectId(), snapshot.eventTypes(), snapshot.targetType(), snapshot.targetUrl(),
            snapshot.secret(), snapshot.enabled(), snapshot.createdByUserId(), snapshot.createdAt()
        ).changeSubscription(request.getEventTypes(), request.getTargetUrl(), request.getEnabled());

        this.subscriptionRepository.save(subscription);

        this.eventBus.dispatch(new WebhookSubscriptionWasChanged(
            snapshot.id().value(), snapshot.projectId(), request.getEventTypes().stream().map(Enum::name).collect(java.util.stream.Collectors.toSet()),
            snapshot.targetType().name(), hostOf(request.getTargetUrl()), request.getEnabled()
        ));

        return null;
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
