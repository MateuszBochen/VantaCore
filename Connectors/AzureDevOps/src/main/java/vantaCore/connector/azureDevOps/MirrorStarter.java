package vantaCore.connector.azureDevOps;

import io.github.mateuszbochen.messenger.spring.Messenger;
import io.github.mateuszbochen.messenger.transport.SetupableTransport;
import io.github.mateuszbochen.messenger.transport.Transport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.HttpGateway.RemoteException;
import vantaCore.connector.azureDevOps.event.EventConsumer;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping;
import vantaCore.connector.azureDevOps.monitoring.MirrorMonitor;
import vantaCore.connector.azureDevOps.sync.InitialSync;
import vantaCore.connector.azureDevOps.sync.Mirror;

import java.util.List;

/** Checks the configuration against VantaCore and Azure DevOps, declares the queues, then mirrors every
 ticket. In that order: a queue collects events from the moment it exists, so a mirror that
 can't work must not leave one behind, and no change may happen between the initial sync and the first event. */
@Component
public class MirrorStarter implements ApplicationRunner, ExitCodeGenerator {

    private static final Logger log = LoggerFactory.getLogger(MirrorStarter.class);
    private static final List<String> TRANSPORTS = List.of("failed", EventConsumer.TRANSPORT);

    private final Mirror mirror;
    private final Messenger messenger;
    private final InitialSync initialSync;
    private final MirrorMonitor monitor;
    private final boolean followEvents;
    private int exitCode = 0;
    private boolean readyToFollow = false;

    public MirrorStarter(
        Mirror mirror,
        Messenger messenger,
        InitialSync initialSync,
        MirrorMonitor monitor,
        @Value("${mirror.follow-events}") boolean followEvents
    ) {
        this.mirror = mirror;
        this.messenger = messenger;
        this.initialSync = initialSync;
        this.monitor = monitor;
        this.followEvents = followEvents;
    }

    @Override
    public void run(ApplicationArguments args) {
        // messenger:stats and the like, which messenger-java runs
        if (args.getNonOptionArgs().stream().anyMatch(argument -> argument.contains(":"))) {
            return;
        }

        List<ProjectMapping> mappings = this.mirror.mappings();
        for (ProjectMapping mapping : mappings) {
            log.info("Project \"{}\" is mirrored to \"{}\" in {}", mapping.projectName(), mapping.azure().project(), mapping.azure().organizationUrl());
        }

        for (String name : TRANSPORTS) {
            Transport transport = this.messenger.getTransports().get(name);
            ((SetupableTransport) transport).setup();
        }
        this.monitor.queuesDeclared();

        int failed = 0;
        try {
            for (ProjectMapping mapping : mappings) {
                failed += this.initialSync.run(this.mirror.vantaCore(), mapping).failed();
            }
        } catch (RemoteException exception) {
            log.error("The initial sync stopped, start the mirror again to continue it: {}", exception.getMessage());
            this.exitCode = 1;
            return;
        }

        if (!this.followEvents) {
            this.exitCode = failed > 0 ? 1 : 0;
            return;
        }
        this.readyToFollow = true;
        log.info("Following the changes of VantaCore");
    }

    /** Whether the events come next: not after an interrupted sync, nor when only the sync was asked for. */
    public boolean isReadyToFollow() {
        return this.readyToFollow;
    }

    /** 1 when the initial sync is incomplete */
    @Override
    public int getExitCode() {
        return this.exitCode;
    }
}
