package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02ClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.T02CourseCohortDto;
import ar.edu.utn.frc.tup.p4.reporting.services.CourseOrganizationVerifier;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Reads each course from course-service under the organization (token and
 * organization_id) and keeps the name, status and dates it answers. Only its
 * dedicated cohort 404 or a strictly matched standard cohort-resource 404 is
 * treated as absent. Explicit selections reject absence (403); platform
 * discovery refuses an incomplete report (409). Other failures, including generic Gateway 404s, remain 503.
 * Logs carry bounded counts and statuses, never an id or a response payload.
 */
@Slf4j
@RequiredArgsConstructor
public class CohortCourseOrganizationVerifier implements CourseOrganizationVerifier {

    /** Code of course-service for a cohort it does not have in the organization. */
    static final String COHORT_NOT_FOUND_CODE = "COURSE_COHORT_NOT_FOUND";

    /** Field named in the 403, without any foreign data. */
    private static final String COURSES_FIELD = "organization_summary.courses";

    /** Name of the dependency in the 503. */
    private static final String DEPENDENCY = "course-service";

    /** Field of the problem body that holds the error code. */
    private static final String CODE_FIELD = "code";

    /** Standard ProblemDetail code published by Courses for absent resources. */
    private static final String STANDARD_NOT_FOUND_CODE = "NOT_FOUND";

    /** Exact resource-specific detail distinguishing this from routing failures. */
    private static final String COHORT_NOT_FOUND_DETAIL = "Course Cohort not found";

    /** Exact problem type published by Courses for absent resources. */
    private static final String RESOURCE_NOT_FOUND_TYPE = "https://tpi.utn.frc/errors/resource-not-found";

    /** Maximum number of already-buffered bytes to parse as a cohort error. */
    private static final int MAX_PROBLEM_BYTES = 8192;

    /** Counter for reports blocked by unavailable or invalid cohort associations. */
    private static final String COHORT_CONFLICT_COUNTER = "backoffice.reporting.platform.summary.cohort.conflicts";

    /** Reads only the problem bodies of rejected cohort lookups. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Client of course-service, without a token: each call signs its own. */
    private final RestClient courses;

    /** Provider of the per-organization service tokens. */
    private final ServiceTokenProvider tokens;

    /** Audience, scope and path of the read of a cohort. */
    private final T02ClientProperties properties;

    /** Records platform export conflicts without tenant or course labels. */
    private final MeterRegistry metrics;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<CourseSummaryItemDto> requireAllInOrganization(final List<CourseSummaryItemDto> selected,
                                                               final UUID organizationId) {
        for (CourseSummaryItemDto course : selected) {
            if (!CanonicalUuids.isCanonical(course.getId())) {
                throw mismatch();
            }
        }
        final Map<String, CourseSummaryItemDto> verified = new LinkedHashMap<>();
        for (CourseSummaryItemDto course : selected) {
            if (!verified.containsKey(course.getId())) {
                final T02CourseCohortDto cohort = findCohort(course.getId(), organizationId)
                        .orElseThrow(CohortCourseOrganizationVerifier::mismatch);
                verified.put(course.getId(), toCourse(course.getId(), cohort));
            }
        }
        return new ArrayList<>(verified.values());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<CourseSummaryItemDto> readOrganizationCourses(final List<String> courseIds,
                                                              final UUID organizationId) {
        for (String courseId : courseIds) {
            if (!CanonicalUuids.isCanonical(courseId)) {
                throw platformCohortUnavailable();
            }
        }
        final Map<String, CourseSummaryItemDto> found = new LinkedHashMap<>();
        for (String courseId : courseIds) {
            if (!found.containsKey(courseId)) {
                final T02CourseCohortDto cohort = findCohort(courseId, organizationId)
                        .orElseThrow(this::platformCohortUnavailable);
                found.put(courseId, toCourse(courseId, cohort));
            }
        }
        return new ArrayList<>(found.values());
    }

    // Empty only when course-service says the organization has no such cohort.
    private Optional<T02CourseCohortDto> findCohort(final String courseId, final UUID organizationId) {
        final String scope = properties.getCohortScope();
        // Snapshot this invocation's actual URI path, including configured Gateway prefixes.
        // The request builder callback is synchronous; no shared verifier state is changed.
        final AtomicReference<String> requestedResourcePath = new AtomicReference<>();
        try {
            final String token = tokens.tokenForOrganization(properties.getAudience(), scope,
                    organizationId);
            final T02CourseCohortDto cohort = courses.get()
                    .uri(builder -> {
                        final URI request = builder.path(properties.getCohortPath())
                                .queryParam(OrganizationContext.ORGANIZATION_QUERY_PARAM, organizationId)
                                .build(courseId);
                        requestedResourcePath.set(request.getRawPath());
                        return request;
                    })
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(T02CourseCohortDto.class);
            if (cohort == null) {
                log.warn("Courses answered the check of a course without a body: the report is not accepted");
                throw unavailable(null);
            }
            return Optional.of(cohort);
        } catch (HttpClientErrorException rejected) {
            if (rejected.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)
                    && isCohortAbsent(rejected, requestedResourcePath.get())) {
                log.debug("Courses cohort-resource absence recognized; the report request will be rejected");
                return Optional.empty();
            }
            throw failureOf(rejected, scope, organizationId);
        } catch (RestClientException unavailable) {
            log.warn("Courses is unavailable for the check of a course: {}",
                    unavailable.getClass().getSimpleName());
            throw unavailable(unavailable);
        } catch (ServiceTokenException noToken) {
            log.warn("No service token for the check of a course in Courses");
            throw unavailable(noToken);
        }
    }

    // Any other 4xx of Courses is a 503.
    private RuntimeException failureOf(final HttpClientErrorException rejected,
                                       final String scope,
                                       final UUID organizationId) {
        if (rejected.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)) {
            // A rejected token is not reused for the next export.
            tokens.invalidateForOrganization(properties.getAudience(), scope,
                    organizationId);
        }
        log.warn("Courses answered {} to the check of a course: the report is "
                + "not accepted", rejected.getStatusCode().value());
        return unavailable(rejected);
    }

    // Both contracts require one small, well-formed JSON object. The standard
    // contract additionally requires the exact resource signature and path.
    private static boolean isCohortAbsent(final HttpClientErrorException rejected, final String requestedResourcePath) {
        final byte[] body = rejected.getResponseBodyAsByteArray();
        if (body.length == 0 || body.length > MAX_PROBLEM_BYTES) {
            return false;
        }
        try {
            final String utf8 = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
            return matchesCohortProblem(utf8, requestedResourcePath);
        } catch (IOException unreadable) {
            return false;
        }
    }

    private static boolean matchesCohortProblem(final String body, final String requestedResourcePath) throws IOException {
        try (JsonParser parser = JSON.getFactory().createParser(body)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            final JsonNode problem = JSON.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(parser);
            return problem != null && problem.isObject()
                    && (matchesDedicatedAbsence(problem)
                        || isStandardCohortAbsence(problem, requestedResourcePath));
        }
    }

    // The legacy code does not require the standard signature, but a supplied status must agree with HTTP 404.
    private static boolean matchesDedicatedAbsence(final JsonNode problem) {
        return hasText(problem, CODE_FIELD, COHORT_NOT_FOUND_CODE)
                && (!problem.has("status") || isNotFoundStatus(problem.get("status")));
    }

    private static boolean isNotFoundStatus(final JsonNode status) {
        return status != null && status.isIntegralNumber() && status.canConvertToInt()
                && status.intValue() == HttpStatus.NOT_FOUND.value();
    }

    private static boolean isStandardCohortAbsence(final JsonNode problem, final String requestedResourcePath) {
        return requestedResourcePath != null && isNotFoundStatus(problem.get("status"))
                && hasText(problem, CODE_FIELD, STANDARD_NOT_FOUND_CODE)
                && hasText(problem, "detail", COHORT_NOT_FOUND_DETAIL)
                && hasText(problem, "type", RESOURCE_NOT_FOUND_TYPE)
                && hasText(problem, "instance", requestedResourcePath);
    }

    private BackofficeException platformCohortUnavailable() {
        metrics.counter(COHORT_CONFLICT_COUNTER).increment();
        log.warn("Platform organization report refused because of an invalid or unavailable cohort association");
        return new BackofficeException(HttpStatus.CONFLICT, BackofficeErrorCode.BACKOFFICE_EXPORT_COHORT_UNAVAILABLE,
                "A registered cohort is invalid or unavailable. Review the organization's cohort associations before retrying.");
    }

    private static boolean hasText(final JsonNode problem, final String field, final String expected) {
        final JsonNode value = problem.get(field);
        return value != null && value.isTextual() && expected.equals(value.textValue());
    }

    // The report prints what course-service says; the cohort label field
    // stays null on legacy items while cohortLabel holds display_name.
    private static CourseSummaryItemDto toCourse(final String courseId, final T02CourseCohortDto cohort) {
        return T02CohortSettingsExtractor.toCourseItem(courseId, cohort);
    }

    private static BackofficeException mismatch() {
        return new BackofficeException(HttpStatus.FORBIDDEN, BackofficeErrorCode.ORGANIZATION_MISMATCH,
                Map.of("field", COURSES_FIELD), "organization_summary.courses has courses of another organization");
    }

    private static ExternalServiceUnavailableException unavailable(final Exception cause) {
        return new ExternalServiceUnavailableException(DEPENDENCY,
                "The courses of the report could not be verified", cause);
    }
}
