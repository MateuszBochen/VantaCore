package vantaCore.application.shared.infrastructure.middleware;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import vantaCore.application.shared.application.dto.Notification;
import vantaCore.application.shared.application.dto.NotificationCollection;
import java.util.Set;

@Service
public class ValidationMiddleware implements Middleware {

    private final Validator validator;

    public ValidationMiddleware(Validator validator) {
        this.validator = validator;
    }

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {

        Object message = envelope.getMessage();

        Set<ConstraintViolation<Object>> violations = validator.validate(message);

        if (!violations.isEmpty()) {
            this.formatErrors(violations);
        }

        return stack.next().handle(envelope, stack);
    }

    private void formatErrors(Set<ConstraintViolation<Object>> violations) {
        NotificationCollection notificationCollection = new NotificationCollection();

        for (ConstraintViolation<Object> v : violations) {
            notificationCollection.append(new Notification(v.getPropertyPath().toString(), v.getMessage(), true));
        }

        notificationCollection.assertAllowed();
    }
}
