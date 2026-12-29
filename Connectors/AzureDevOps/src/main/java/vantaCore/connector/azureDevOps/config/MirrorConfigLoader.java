package vantaCore.connector.azureDevOps.config;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reads mirror.yml and checks what can be checked without calling anything. Not bound as Spring
 properties, which would drop the spaces of keys such as "In progress". ${VARIABLES} are resolved in
 values, so tokens can stay in the environment. */
@Component
public class MirrorConfigLoader {

    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1");

    private final Environment environment;
    private final ObjectMapper mapper = YAMLMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(MapperFeature.ACCEPT_CASE_INSENSITIVE_ENUMS)
        .build();

    public MirrorConfigLoader(Environment environment) {
        this.environment = environment;
    }

    public MirrorConfig load(Path file) {
        if (!Files.isRegularFile(file)) {
            throw new InvalidMirrorConfigException(List.of("the file " + file + " does not exist"));
        }

        MirrorConfig config;
        try {
            config = this.mapper.treeToValue(resolve(this.mapper.readTree(file.toFile())), MirrorConfig.class);
        } catch (JsonProcessingException exception) {
            // getOriginalMessage(): without the excerpt of the source, which could hold a token
            throw new InvalidMirrorConfigException(List.of(file + ": " + exception.getOriginalMessage()));
        } catch (IllegalArgumentException exception) {
            throw new InvalidMirrorConfigException(List.of(file + ": " + exception.getMessage()));
        } catch (IOException exception) {
            throw new InvalidMirrorConfigException(List.of("the file " + file + " cannot be read"));
        }

        List<String> problems = config == null ? List.of("the file " + file + " is empty") : check(config);
        if (!problems.isEmpty()) {
            throw new InvalidMirrorConfigException(problems);
        }

        return config;
    }

    private JsonNode resolve(JsonNode node) {
        if (node instanceof TextNode text) {
            return new TextNode(this.environment.resolveRequiredPlaceholders(text.textValue()));
        }
        if (node instanceof ObjectNode object) {
            for (Map.Entry<String, JsonNode> property : object.properties()) {
                property.setValue(resolve(property.getValue()));
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                array.set(i, resolve(array.get(i)));
            }
        }

        return node;
    }

    private static List<String> check(MirrorConfig config) {
        List<String> problems = new ArrayList<>();
        if (config.vantacore() == null) {
            problems.add("vantacore is missing");
        } else {
            checkUrl("vantacore.baseUrl", config.vantacore().baseUrl(), false, problems);
            checkSecret("vantacore.accessToken", config.vantacore().accessToken(), problems);
        }
        if (config.projects().isEmpty()) {
            problems.add("projects is empty");
        }

        Set<UUID> ids = new HashSet<>();
        for (int i = 0; i < config.projects().size(); i++) {
            MirrorConfig.Project project = config.projects().get(i);
            String path = "projects[" + i + "]";
            if (project.id() == null) {
                problems.add(path + ".id is missing");
            } else if (!ids.add(project.id())) {
                problems.add(path + ".id is the same as in another project");
            }
            if (project.azure() == null) {
                problems.add(path + ".azure is missing");
            } else {
                // The token goes along with every request, so never over plain HTTP
                checkUrl(path + ".azure.organizationUrl", project.azure().organizationUrl(), true, problems);
                checkSecret(path + ".azure.accessToken", project.azure().accessToken(), problems);
                if (isBlank(project.azure().project())) {
                    problems.add(path + ".azure.project is missing");
                }
            }
            if (project.types().isEmpty()) {
                problems.add(path + ".types is empty");
            }
            project.types().forEach((name, type) -> {
                if (type == null || isBlank(type.workItemType())) {
                    problems.add(path + ".types." + name + ".workItemType is missing");
                }
            });
        }

        return problems;
    }

    private static void checkUrl(String path, String value, boolean secure, List<String> problems) {
        if (isBlank(value)) {
            problems.add(path + " is missing");
            return;
        }
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException exception) {
            problems.add(path + " is not a valid URL");
            return;
        }
        if (uri.getHost() == null || !Set.of("http", "https").contains(String.valueOf(uri.getScheme()))) {
            problems.add(path + " must start with https:// or http://");
        } else if (secure && !uri.getScheme().equals("https") && !LOOPBACK_HOSTS.contains(uri.getHost())) {
            problems.add(path + " must use https");
        }
    }

    private static void checkSecret(String path, Secret secret, List<String> problems) {
        if (secret == null || isBlank(secret.value())) {
            problems.add(path + " is missing");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
