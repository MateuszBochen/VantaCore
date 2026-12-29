package vantaCore.connector.azureDevOps.config;

import java.util.List;

/** Everything found wrong at once, so the configuration isn't fixed one restart at a time. */
public class InvalidMirrorConfigException extends RuntimeException {

    private final List<String> problems;

    public InvalidMirrorConfigException(List<String> problems) {
        super("The configuration of the mirror is invalid:\n  - " + String.join("\n  - ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return this.problems;
    }
}
