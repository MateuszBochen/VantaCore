package vantaCore.application.shared.infrastructure.middleware;

import org.springframework.stereotype.Service;
import io.github.mateuszbochen.messenger.Envelope;
import io.github.mateuszbochen.messenger.middleware.Middleware;
import io.github.mateuszbochen.messenger.middleware.MiddlewareStack;
import vantaCore.application.shared.domain.accessControl.RequiresResource;
import vantaCore.application.shared.infrastructure.security.ResourceAuthorizationChecker;

@Service
public class ResourceAuthorizationMiddleware implements Middleware {

    private final ResourceAuthorizationChecker checker;

    public ResourceAuthorizationMiddleware(ResourceAuthorizationChecker checker) {
        this.checker = checker;
    }

    @Override
    public Envelope handle(Envelope envelope, MiddlewareStack stack) {
        RequiresResource annotation = envelope.getMessage().getClass().getAnnotation(RequiresResource.class);

        if (annotation != null) {
            this.checker.assertGranted(annotation.value());
        }

        return stack.next().handle(envelope, stack);
    }
}
