package vantaCore.connector.azureDevOps;

import io.github.mateuszbochen.messenger.spring.Messenger;
import io.github.mateuszbochen.messenger.transport.SetupableTransport;
import io.github.mateuszbochen.messenger.transport.Transport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.config.MirrorConfigLoader;
import vantaCore.connector.azureDevOps.mapping.MappingResolver;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping;

import java.nio.file.Path;
import java.util.List;

/** Checks the configuration against VantaCore and Azure DevOps, then declares the queues. In that
 order: a queue collects events from the moment it exists, so a mirror that can't work must not
 leave one behind. */
@Component
public class MirrorStarter implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MirrorStarter.class);
    private static final List<String> TRANSPORTS = List.of("failed", "events");

    private final MirrorConfigLoader configLoader;
    private final MappingResolver mappingResolver;
    private final Messenger messenger;
    private final Path configFile;

    public MirrorStarter(
        MirrorConfigLoader configLoader,
        MappingResolver mappingResolver,
        Messenger messenger,
        @Value("${mirror.config-file}") Path configFile
    ) {
        this.configLoader = configLoader;
        this.mappingResolver = mappingResolver;
        this.messenger = messenger;
        this.configFile = configFile;
    }

    @Override
    public void run(ApplicationArguments args) {
        MirrorConfig config = this.configLoader.load(this.configFile);
        List<ProjectMapping> mappings = this.mappingResolver.resolve(config);
        for (ProjectMapping mapping : mappings) {
            log.info("Project \"{}\" is mirrored to \"{}\" in {}", mapping.projectName(), mapping.azure().project(), mapping.azure().organizationUrl());
        }

        for (String name : TRANSPORTS) {
            Transport transport = this.messenger.getTransports().get(name);
            ((SetupableTransport) transport).setup();
        }
        log.info("The configuration is valid and the queues exist. Synchronization is not implemented yet (VCP-17, VCP-18).");
    }
}
