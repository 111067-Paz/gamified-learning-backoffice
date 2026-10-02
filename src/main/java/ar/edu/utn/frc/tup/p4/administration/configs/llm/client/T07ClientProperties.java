package ar.edu.utn.frc.tup.p4.administration.configs.llm.client;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the HTTP client to llm-service (T07) admin endpoints
 * (app.integration.t07, task 04-T1). Off by default: the stubs answer.
 */
@Getter
@Setter
@NoArgsConstructor
@Validated
@ConfigurationProperties(prefix = "app.integration.t07")
public class T07ClientProperties {

    /** Default connect and read timeout, in ms (Skill Hub: 3 s). */
    private static final long DEFAULT_TIMEOUT_MS = 3_000L;

    /** Default attempts of a read: the first one plus one retry. */
    private static final int DEFAULT_MAX_READ_ATTEMPTS = 2;

    /** Default pause between read attempts, in ms. */
    private static final long DEFAULT_RETRY_BACKOFF_MS = 200L;

    /** Whether the real client replaces the stubs. */
    private boolean enabled;

    /** Admin prefix of llm-service behind the Gateway (pending C1). */
    @NotBlank
    private String adminPath = "/api/llm/admin";

    /** Audience of the service token: the Eureka id of llm-service. */
    @NotBlank
    private String audience = "llm-service";

    /** Scope of the service token required by T07 (pending C1). */
    @NotBlank
    private String scope = "llm.calibration.manage";

    /** Connect timeout, in ms. */
    @Positive
    private long connectTimeoutMs = DEFAULT_TIMEOUT_MS;

    /** Read timeout, in ms. */
    @Positive
    private long readTimeoutMs = DEFAULT_TIMEOUT_MS;

    /** Total attempts of a GET, the first one included. */
    @Min(1)
    private int maxReadAttempts = DEFAULT_MAX_READ_ATTEMPTS;

    /** Pause between read attempts, in ms. */
    @Min(0)
    private long retryBackoffMs = DEFAULT_RETRY_BACKOFF_MS;
}
