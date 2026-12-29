package vantaCore.connector.azureDevOps;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import vantaCore.connector.azureDevOps.config.InvalidMirrorConfigException;
import vantaCore.connector.azureDevOps.config.MirrorConfig;
import vantaCore.connector.azureDevOps.config.MirrorConfig.DeleteAction;
import vantaCore.connector.azureDevOps.config.MirrorConfigLoader;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MirrorConfigLoaderTest {

    @TempDir
    Path directory;

    private final MirrorConfigLoader loader = new MirrorConfigLoader(
        new MockEnvironment().withProperty("VANTACORE_TOKEN", "vc-secret").withProperty("AZURE_DEVOPS_TOKEN", "azure-secret"));

    @Test
    void readsTheExample() {
        MirrorConfig config = this.loader.load(Path.of("mirror.example.yml"));

        MirrorConfig.Project project = config.projects().get(0);
        assertThat(config.vantacore().accessToken().value()).isEqualTo("vc-secret");
        assertThat(project.states()).containsEntry("In progress", "Active");
        assertThat(project.types().get("Bug").states()).containsEntry("Tested", "Resolved");
        assertThat(project.onDelete()).isEqualTo(new MirrorConfig.OnDelete(DeleteAction.STATE, "Removed"));
        assertThat(config.toString()).doesNotContain("secret");
    }

    @Test
    void reportsEverythingThatIsMissing() {
        assertThatThrownBy(() -> load("""
            projects:
              - azure: { organizationUrl: "http://dev.azure.com/x" }
                types: { Story: {} }
            """)).isInstanceOfSatisfying(InvalidMirrorConfigException.class, exception -> assertThat(exception.problems()).containsExactly(
            "vantacore is missing",
            "projects[0].id is missing",
            "projects[0].azure.organizationUrl must use https",
            "projects[0].azure.accessToken is missing",
            "projects[0].azure.project is missing",
            "projects[0].types.Story.workItemType is missing"
        ));
    }

    @Test
    void refusesUnknownSettingsAndVariables() {
        assertThatThrownBy(() -> load("vantacore: { baseURL: http://api }")).isInstanceOf(InvalidMirrorConfigException.class).hasMessageContaining("baseURL");
        assertThatThrownBy(() -> load("vantacore: { baseUrl: \"${NOPE}\" }")).isInstanceOf(InvalidMirrorConfigException.class).hasMessageContaining("NOPE");
        assertThatThrownBy(() -> load("")).isInstanceOf(InvalidMirrorConfigException.class);
        assertThatThrownBy(() -> this.loader.load(this.directory.resolve("none.yml"))).isInstanceOf(InvalidMirrorConfigException.class).hasMessageContaining("does not exist");
    }

    private void load(String yaml) throws Exception {
        this.loader.load(Files.writeString(this.directory.resolve("mirror.yml"), yaml));
    }
}
