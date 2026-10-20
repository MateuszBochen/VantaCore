package vantaCore.application.userSettings.appliaction.command.saveUserSettings;

import org.springframework.stereotype.Component;
import vantaCore.application.userSettings.domain.event.UserSettingsWereSaved;
import vantaCore.application.shared.application.event.EventBusInterface;
import vantaCore.application.shared.application.command.CommandHandlerInterface;
import vantaCore.application.shared.application.security.CurrentUserProviderInterface;
import vantaCore.application.user.domain.vo.UserId;
import vantaCore.application.userSettings.domain.UserSettingsAggregate;
import vantaCore.application.userSettings.domain.repository.UserSettingsRepositoryInterface;

@Component
final public class SaveUserSettingsCommandHandler implements CommandHandlerInterface<SaveUserSettingsCommand> {

    private final UserSettingsRepositoryInterface repository;
    private final CurrentUserProviderInterface currentUserProvider;
    private final EventBusInterface eventBus;

    public SaveUserSettingsCommandHandler(UserSettingsRepositoryInterface repository, CurrentUserProviderInterface currentUserProvider, EventBusInterface eventBus) {
        this.repository = repository;
        this.currentUserProvider = currentUserProvider;
        this.eventBus = eventBus;
    }

    @Override
    public Void handle(SaveUserSettingsCommand command) {
        UserId userId = this.currentUserProvider.getCurrentUserId();

        this.repository.save(UserSettingsAggregate.of(userId.value(), command.getSettings()));

        this.eventBus.dispatch(new UserSettingsWereSaved(
            userId.value(), command.getSettings() == null ? java.util.Set.of() : command.getSettings().keySet()
        ));

        return null;
    }
}
