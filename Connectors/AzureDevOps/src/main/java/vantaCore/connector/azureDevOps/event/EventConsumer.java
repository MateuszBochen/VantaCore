package vantaCore.connector.azureDevOps.event;

import io.github.mateuszbochen.messenger.spring.Messenger;
import io.github.mateuszbochen.messenger.worker.Worker;
import io.github.mateuszbochen.messenger.worker.WorkerOptions;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;

/** Applies the events of the queue one after the other, so in the order VantaCore published them. When the
 application is asked to stop, the current event is finished first. */
@Component
public class EventConsumer implements SmartLifecycle {

    public static final String TRANSPORT = "events";

    private final Messenger messenger;
    private final CountDownLatch ended = new CountDownLatch(1);
    private Worker worker;
    private boolean stopping = false;
    private volatile boolean running = false;

    public EventConsumer(Messenger messenger) {
        this.messenger = messenger;
    }

    /** Returns when the application is asked to stop. */
    public void consume() {
        synchronized (this) {
            if (this.stopping) {
                return;
            }
            this.worker = Worker.builder(this.messenger.getRoutableBus())
                .eventDispatcher(this.messenger.getEventDispatcher())
                .receiver(TRANSPORT, this.messenger.getTransports().get(TRANSPORT))
                .build();
        }
        try {
            this.worker.run(WorkerOptions.DEFAULTS.withKeepalive(Duration.ofSeconds(5)));
        } finally {
            this.ended.countDown();
        }
    }

    @Override
    public void start() {
        this.running = true;
    }

    @Override
    public void stop() {
        stop(() -> { });
    }

    @Override
    public void stop(Runnable callback) {
        this.running = false;
        Worker started;
        synchronized (this) {
            this.stopping = true;
            started = this.worker;
        }
        if (started == null) {
            callback.run();
            return;
        }
        started.stop();
        // Spring waits for the callback, for as long as spring.lifecycle.timeout-per-shutdown-phase
        Thread.ofVirtual().name("mirror-stop").start(() -> {
            try {
                this.ended.await();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            callback.run();
        });
    }

    @Override
    public boolean isRunning() {
        return this.running;
    }

    /** Stops before everything the handler uses. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }
}
