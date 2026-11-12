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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads each course from course-service under the organization (token and
 * organization_id) and keeps the name, status and dates it answers. Only its
 * 404 COURSE_COHORT_NOT_FOUND is a foreign course (403); any other failure,
 * a Gateway 404 included, is a 503. Logs carry statuses, never an id.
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

    /** Keys of the cohort settings that hold its display name, in order of preference. */
    private static final List<String> DISPLAY_NAME_KEYS =
            List.of("displayName", "display_name", "name", "cohortName", "cohort_name");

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
        for (String courseId : courseIds) {
            if (CanonicalUuids.isCanonical(courseId) && !found.containsKey(courseId)) {
                findCohort(courseId, organizationId)
                        .ifPresent(cohort -> found.put(courseId, toCourse(courseId, cohort)));
            }
        }
        return new ArrayList<>(found.values());
    }

    // Empty only when course-service says the organization has no such cohort.
    private Optional<T02CourseCohortDto> findCohort(final String courseId, final UUID organizationId) {
        final String scope = properties.getCohortScope();
        try {
            final String token = tokens.tokenForOrganization(properties.getAudience(), scope,
                    organizationId);
            final T02CourseCohortDto cohort = courses.get()
                    .uri(builder -> builder.path(properties.getCohortPath())
                            .queryParam(OrganizationContext.ORGANIZATION_QUERY_PARAM, organizationId)
                            .build(courseId))
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(T02CourseCohortDto.class);
            if (cohort == null) {
                log.warn("Courses answered the check of a course without a body: the report is not accepted");
                throw unavailable(null);
            }
            return Optional.of(cohort);
        } catch (HttpClientErrorException rejected) {
            if (rejected.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND) && isForeignCohort(rejected)) {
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

    // A Gateway 404 or a missing route carries another code (or none): only
    // course-service saying it has no such cohort is a foreign course.
    private static boolean isForeignCohort(final HttpClientErrorException rejected) {
        try {
            final JsonNode problem = JSON.readTree(rejected.getResponseBodyAsString());
            final JsonNode code = problem == null ? null : problem.get(CODE_FIELD);
            return code != null && code.isTextual() && COHORT_NOT_FOUND_CODE.equals(code.textValue());
        } catch (IOException unreadable) {
            return false;
        }
    }

    // The report prints what course-service says; the cohort label has no
    // source there, so it is left empty rather than taken from the caller.
    private static CourseSummaryItemDto toCourse(final String courseId, final T02CourseCohortDto cohort) {
        return CourseSummaryItemDto.builder()
                .id(courseId)
                .name(nameOf(cohort))
                .cohort(null)
                .status(cohort.getStatus())
                .startDate(cohort.getStartDate())
                .endDate(cohort.getEndDate())
                .build();
    }

    // The name the courses list shows: the display name of the cohort, or its course.
    private static String nameOf(final T02CourseCohortDto cohort) {
        final Map<String, Object> settings = cohort.getSettings();
        if (settings != null) {
            for (String key : DISPLAY_NAME_KEYS) {
                if (settings.get(key) instanceof String name && !name.isBlank()) {
                    return name.trim();
                }
            }
        }
        return cohort.getCourseBaseName();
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
