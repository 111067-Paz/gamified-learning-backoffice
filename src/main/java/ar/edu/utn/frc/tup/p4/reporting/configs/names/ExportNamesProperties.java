package ar.edu.utn.frc.tup.p4.reporting.configs.names;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings of the clients that look up names for the exports
 * (app.integration.export-names, #254), only used with
 * reporting.export.names-enabled: the names of students and authors in Users
 * (T01) and the name of a course in Courses (T02). The base path and the
 * audience of Courses come from app.integration.t02.
 */
@Getter
@Setter
@NoArgsConstructor
@Validated
@ConfigurationProperties(prefix = "app.integration.export-names")
public class ExportNamesProperties {

    /** Most ids users-service takes in one batch lookup. */
    public static final int USERS_MAX_BATCH = 200;

    /** Default connect timeout, in ms. */
    private static final long DEFAULT_CONNECT_TIMEOUT_MS = 2_000L;

    /** Default read timeout, in ms: the 3 s of the service-token skill. */
    private static final long DEFAULT_READ_TIMEOUT_MS = 3_000L;

    /** users-service base path behind the Gateway. */
    @NotBlank
    private String usersBasePath = "/api/users";

    /** Audience of the service token for users-service. */
    @NotBlank
    private String usersAudience = "users-service";

    /** Scope users-service checks on the batch name lookup. */
    @NotBlank
    private String usersDirectoryScope = "users.directory.by-ids";

    /** Batch name lookup, relative to the users base path. */
    @NotBlank
    private String usersDirectoryPath = "/by-ids";

    /** Ids sent in one batch lookup: 1 to 200, as users-service accepts. */
    @Min(1)
    @Max(USERS_MAX_BATCH)
    private int usersBatchSize = USERS_MAX_BATCH;

    /** Scope course-service checks on the read of a cohort. */
    @NotBlank
    private String cohortScope = "course.cohorts.read";

    /** Read of a cohort under the courses base path, by {courseCohortId}. */
    @NotBlank
    private String cohortPath = "/course-cohorts/{courseCohortId}";

    /** Connect timeout, in ms. */
    @Positive
    private long connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS;

    /** Read timeout, in ms. */
    @Positive
    private long readTimeoutMs = DEFAULT_READ_TIMEOUT_MS;
}
