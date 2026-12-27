package vantaCore.application.importExport.domain.event;

import java.util.UUID;

/** Never the API token, nor the e-mail of the external account it belongs to. */
public record ImportConnectionWasCreated(UUID connectionId, UUID projectId, String provider, String baseUrl, String sourceProject) {
}
