package vantaCore.application.shared.infrastructure.transaction;

import org.springframework.beans.factory.DisposableBean;

import java.util.concurrent.Executor;

/** An Executor whose tasks submitted inside a transaction start only after it commits (see
 AfterCommit) - for the background pools that react to a change (automation, webhook delivery,
 import jobs, AsyncEvent handlers): starting earlier they could read data that isn't committed yet,
 or act on a change that then rolls back. Shuts the wrapped pool down with the context. */
public final class AfterCommitExecutor implements Executor, DisposableBean {

    private final Executor delegate;

    public AfterCommitExecutor(Executor delegate) {
        this.delegate = delegate;
    }

    @Override
    public void execute(Runnable task) {
        AfterCommit.run(() -> this.delegate.execute(task));
    }

    @Override
    public void destroy() throws Exception {
        if (this.delegate instanceof DisposableBean disposable) {
            disposable.destroy();
        }
    }
}
