package ar.edu.utn.frc.tup.p4.reporting.configs.t02;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * Settings of the HTTP client to course-service (T02, Cursos y Matricula) used to
 * check the cohort membership of a professor (app.integration.t02). The client
 * exists only when reporting.access.t02-membership-enabled is true.
 */
@Getter
@Setter
@NoArgsConstructor
@Validated
@ConfigurationProperties(prefix = "app.integration.t02")
public class T02ClientProperties {

    /** Default connect timeout, in ms: a membership check sits on the path of a report. */
    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 2_000L;

    /** Default read timeout, in ms. */
    private static final long DEFAULT_READ_TIMEOUT_MS = 2_500L;

    /** Default attempts of a read: the first one plus one retry. */
    private static final int DEFAULT_MAX_READ_ATTEMPTS = 2;

    /** Default pause between read attempts, in ms. */
    private static final long DEFAULT_RETRY_BACKOFF_MS = 200L;

    /** course-service base path behind the Gateway. */
    @NotBlank
    private String basePath = "/api/course";

    /** Audience of the service token: the Eureka id of course-service. */
    @NotBlank
    private String audience = "course-service";

    /** Scope that course-service checks on the service teaching membership lookup. */
    @NotBlank
    private String membershipScope = "course.teaching-membership.read";

    /** Cohort roles that count as teaching staff; a student never does. */
    @NotEmpty
    private List<String> teacherRoles = List.of("PROFESSOR", "PROFESSOR_READ_ONLY");

    /** Connect timeout, in ms. */
    @Positive
    private long connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS;

    /** Read timeout, in ms. */
    @Positive
    private long readTimeoutMs = DEFAULT_READ_TIMEOUT_MS;

    /** Total attempts of a GET, the first one included. */
    @Min(1)
    private int maxReadAttempts = DEFAULT_MAX_READ_ATTEMPTS;

    /** Pause between read attempts, in ms. */
    @Min(0)
    private long retryBackoffMs = DEFAULT_RETRY_BACKOFF_MS;
}
