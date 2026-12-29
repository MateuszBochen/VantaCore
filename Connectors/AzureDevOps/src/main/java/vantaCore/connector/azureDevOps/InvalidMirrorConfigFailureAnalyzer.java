package vantaCore.connector.azureDevOps;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import vantaCore.connector.azureDevOps.config.InvalidMirrorConfigException;

/** Prints the list of problems instead of a stack trace. */
public class InvalidMirrorConfigFailureAnalyzer extends AbstractFailureAnalyzer<InvalidMirrorConfigException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, InvalidMirrorConfigException cause) {
        return new FailureAnalysis(cause.getMessage(), "Fix the configuration of the mirror (see mirror.example.yml) and start it again.", cause);
    }
}
