package vantaCore.application.shared.application.command;

import org.springframework.stereotype.Service;
import io.github.mateuszbochen.messenger.handler.MessageHandler;

/**
 * C - command name
 */
public interface CommandHandlerInterface<C> extends MessageHandler<C, Void> {
}
