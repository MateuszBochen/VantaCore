package vantaCore.connector.azureDevOps.sync;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import vantaCore.connector.azureDevOps.config.InvalidMirrorConfigException;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.config.MirrorConfigLoader;
import vantaCore.connector.azureDevOps.mapping.MappingResolver;
import vantaCore.connector.azureDevOps.mapping.ProjectMapping;
import vantaCore.connector.azureDevOps.vantacore.VantaCoreClient;

import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The checked configuration and the users of VantaCore. Read on first use, because messenger:failed:retry
 handles events without going through MirrorStarter. */
@Component
public class Mirror {

    private final MirrorConfigLoader configLoader;
    private final MappingResolver mappingResolver;
    private final VantaCoreClient vantaCore;
    private final Path configFile;
    private MirrorConfig config;
    private List<ProjectMapping> mappings;
    private Map<UUID, String> emails = new HashMap<>();

    public Mirror(
        MirrorConfigLoader configLoader,
        MappingResolver mappingResolver,
        VantaCoreClient vantaCore,
        @Value("${mirror.config-file}") Path configFile
    ) {
        this.configLoader = configLoader;
        this.mappingResolver = mappingResolver;
        this.vantaCore = vantaCore;
        this.configFile = configFile;
    }

    /** @throws InvalidMirrorConfigException when the mirror cannot work with it */
    public synchronized List<ProjectMapping> mappings() {
        if (this.mappings == null) {
            MirrorConfig loaded = this.configLoader.load(this.configFile);
            List<ProjectMapping> resolved = this.mappingResolver.resolve(loaded);
            Map<UUID, String> users = this.vantaCore.getEmails(loaded.vantacore());
            String serviceUser = loaded.vantacore().serviceUser();
            if (serviceUser != null && users.values().stream().noneMatch(serviceUser::equalsIgnoreCase)) {
                throw new InvalidMirrorConfigException(List.of("vantacore.serviceUser: VantaCore has no user with this e-mail"));
            }
            this.config = loaded;
            this.emails = new HashMap<>(users);
            this.mappings = resolved;
        }

        return this.mappings;
    }

    public MirrorConfig.VantaCore vantaCore() {
        mappings();

        return this.config.vantacore();
    }

    /** Empty when the project is not mirrored. */
    public Optional<ProjectMapping> mapping(UUID projectId) {
        return mappings().stream().filter(mapping -> mapping.projectId().equals(projectId)).findFirst();
    }

    /** Checks the mapping of a project whose settings changed. One that no longer fits stays in use, as it is
     still right for the other tickets.
     @return what is wrong, empty when nothing is */
    public synchronized List<String> refresh(UUID projectId) {
        List<ProjectMapping> current = mappings();
        try {
            ProjectMapping refreshed = this.mappingResolver.resolve(this.config, projectId);
            this.mappings = current.stream().map(mapping -> mapping.projectId().equals(projectId) ? refreshed : mapping).toList();
            return List.of();
        } catch (InvalidMirrorConfigException exception) {
            return exception.problems();
        }
    }

    /** E-mails by user id. The users are only read again when there is one that was never seen. */
    public synchronized Map<UUID, String> emails(Collection<UUID> userIds) {
        mappings();
        if (!this.emails.keySet().containsAll(userIds)) {
            this.emails.putAll(this.vantaCore.getEmails(this.config.vantacore()));
            // someone deleted meanwhile, not to be looked for again
            userIds.forEach(id -> this.emails.putIfAbsent(id, ""));
        }

        Map<UUID, String> found = new HashMap<>();
        for (UUID id : userIds) {
            String email = this.emails.get(id);
            if (!email.isEmpty()) {
                found.put(id, email);
            }
        }

        return found;
    }

    /** Whether it is the account the mirror itself uses: following its own changes would be a loop. */
    public boolean isServiceUser(UUID userId) {
        String serviceUser = vantaCore().serviceUser();

        return userId != null && serviceUser != null && serviceUser.equalsIgnoreCase(emails(List.of(userId)).get(userId));
    }
}
