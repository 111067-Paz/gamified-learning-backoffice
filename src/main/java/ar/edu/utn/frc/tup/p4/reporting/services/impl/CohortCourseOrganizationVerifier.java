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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.URI;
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
 * treated as absent. Explicit selections reject absence (403); discovery can
 * omit it. Other failures, including generic Gateway 404s, remain 503.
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

    /** Reads the error code of a rejected read. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** Client of course-service, without a token: each call signs its own. */
    private final RestClient courses;

    /** Provider of the per-organization service tokens. */
    private final ServiceTokenProvider tokens;

    /** Audience, scope and path of the read of a cohort. */
    private final T02ClientProperties properties;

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
        final Map<String, CourseSummaryItemDto> found = new LinkedHashMap<>();
        int unavailableCount = 0;
        for (String courseId : courseIds) {
            if (CanonicalUuids.isCanonical(courseId) && !found.containsKey(courseId)) {
                final Optional<T02CourseCohortDto> cohort = findCohort(courseId, organizationId);
                if (cohort.isPresent()) {
                    found.put(courseId, toCourse(courseId, cohort.get()));
                } else {
                    unavailableCount++;
                }
            }
        }
        if (unavailableCount > 0) {
            log.warn("Organization report discovery omitted unavailable cohorts: requested={} included={} unavailable={}",
                    courseIds.size(), found.size(), unavailableCount);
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
                    && isForeignCohort(rejected, requestedResourcePath.get())) {
                log.debug("Courses cohort-resource absence recognized; caller policy decides rejection or discovery omission");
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

    // Preserve the dedicated contract, then narrowly recognize the observed
    // standard response. The instance must name this exact requested resource.
    private static boolean isForeignCohort(final HttpClientErrorException rejected, final String requestedResourcePath) {
        try {
            final JsonNode problem = JSON.readTree(rejected.getResponseBodyAsString());
            final JsonNode code = problem == null ? null : problem.get(CODE_FIELD);
            if (code != null && code.isTextual() && COHORT_NOT_FOUND_CODE.equals(code.textValue())) {
                return true;
            }
            if (requestedResourcePath == null || problem == null || !problem.isObject()
                    || !hasText(problem, CODE_FIELD, STANDARD_NOT_FOUND_CODE)) {
                return false;
            }
            return isStandardCohortAbsence(rejected.getResponseBodyAsString(), requestedResourcePath);
        } catch (IOException unreadable) {
            return false;
        }
    }

    // A local strict reader rejects duplicate fields and trailing documents only
    // for the new standard branch, without changing application or legacy parsing.
    private static boolean isStandardCohortAbsence(final String body, final String requestedResourcePath) throws IOException {
        try (JsonParser parser = JSON.getFactory().createParser(body)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            final JsonNode problem = JSON.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(parser);
            final JsonNode status = problem.get("status");
            return status != null && status.isIntegralNumber() && status.canConvertToInt()
                    && status.intValue() == HttpStatus.NOT_FOUND.value()
                    && hasText(problem, CODE_FIELD, STANDARD_NOT_FOUND_CODE)
                    && hasText(problem, "detail", COHORT_NOT_FOUND_DETAIL)
                    && hasText(problem, "type", RESOURCE_NOT_FOUND_TYPE)
                    && hasText(problem, "instance", requestedResourcePath);
        }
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
