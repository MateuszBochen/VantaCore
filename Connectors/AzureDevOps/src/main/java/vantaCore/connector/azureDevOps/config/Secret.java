package vantaCore.connector.azureDevOps.config;

import com.fasterxml.jackson.annotation.JsonCreator;

/** An access token that can't end up in a log by accident. */
public record Secret(String value) {

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public Secret {
    }

    @Override
    public String toString() {
        return "***";
    }
}
