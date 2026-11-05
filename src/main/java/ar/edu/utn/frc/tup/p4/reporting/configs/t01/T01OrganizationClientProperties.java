package ar.edu.utn.frc.tup.p4.reporting.configs.t01;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Settings of the HTTP client to users-service (T01) that reads the name of
 * an organization (app.integration.t01-organization), only with
 * reporting.access.t01-organization-name-enabled. The route and the scope
 * were agreed in tpi-users#259; the endpoint is not deployed yet.
 */
@Getter
@Setter
@NoArgsConstructor
@Validated
@ConfigurationProperties(prefix = "app.integration.t01-organization")
public class T01OrganizationClientProperties {

    /** Default connect timeout, in ms: a report waits for this call. */
    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 2_000L;

    /** Default read timeout, in ms. */
    private static final long DEFAULT_READ_TIMEOUT_MS = 2_500L;

    /** Default attempts of a read: the first one plus one retry. */
    private static final int DEFAULT_MAX_READ_ATTEMPTS = 2;

    /** Default pause between read attempts, in ms. */
    private static final long DEFAULT_RETRY_BACKOFF_MS = 200L;

    /** Default time a name is kept: it changes very little. */
    private static final Duration DEFAULT_CACHE_TTL = Duration.ofMinutes(10);

    /** Default time a failed lookup is not asked again. */
    private static final Duration DEFAULT_FAILURE_TTL = Duration.ofMinutes(1);

    /** users-service base path behind the Gateway. */
    @NotBlank
    private String basePath = "/api/users";

    /** Audience of the service token: the Eureka id of users-service. */
    @NotBlank
    private String audience = "users-service";

    /** Scope that users-service checks on the organization lookup. */
    @NotBlank
    private String scope = "users.organizations.read";

    /** Lookup route, relative to the base path; {organizationId} is the id. */
    @NotBlank
    private String organizationPath = "/organizations/{organizationId}";

    /** Connect timeout, in ms. */
    @Positive
    private long connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS;

    /** Read timeout, in ms. */
    @Positive
    private long readTimeoutMs = DEFAULT_READ_TIMEOUT_MS;

    /** Total attempts of a GET, the first one included. */
    @Min(1)
    private int maxReadAttempts = DEFAULT_MAX_READ_ATTEMPTS;

    /** Pause between attempts, in ms. */
    @Positive
    private long retryBackoffMs = DEFAULT_RETRY_BACKOFF_MS;

    /** How long a name read from T01 is kept. */
    @NotNull
    private Duration cacheTtl = DEFAULT_CACHE_TTL;

    /** How long a failed lookup is remembered, so a report does not wait. */
    @NotNull
    private Duration failureTtl = DEFAULT_FAILURE_TTL;
}
