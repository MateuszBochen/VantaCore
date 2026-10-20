package vantaCore.application.sso.domain.event;

/** Never the client secret - clientSecretSet only says whether one is stored. */
public record SsoProviderWasConfigured(
    String provider,
    boolean enabled,
    String displayName,
    String clientId,
    String tenantId,
    String issuerUrl,
    boolean autoProvisionUsers,
    boolean clientSecretSet
) {
}
