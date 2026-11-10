package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.configs.names.ExportNameClients;
import ar.edu.utn.frc.tup.p4.reporting.configs.names.ExportNamesClientConfig;
import ar.edu.utn.frc.tup.p4.reporting.configs.names.ExportNamesProperties;
import ar.edu.utn.frc.tup.p4.reporting.services.CourseOrganizationVerifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Checks with course-service that each course belongs to the organization:
 * one read of the cohort per course, asserting the organization in the token
 * and in organization_id. A 404 means the course is not of that organization;
 * anything else that is not a success fails closed, and no course is skipped.
 * Logs carry statuses, never an identifier.
 */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = ExportNamesClientConfig.ENABLED_PROPERTY, havingValue = "true")
public class CohortCourseOrganizationVerifier implements CourseOrganizationVerifier {

    /** Field named in the 403, without any foreign data. */
    private static final String COURSES_FIELD = "organization_summary.courses";

    /** Name of the dependency in the 503. */
    private static final String DEPENDENCY = "course-service";

    /** Client of course-service, its token audience and the token provider. */
    private final ExportNameClients clients;

    /** Path and scope of the read of a cohort. */
    private final ExportNamesProperties properties;

    /**
     * {@inheritDoc}
     */
    @Override
    public void requireAllInOrganization(final Collection<String> courseIds, final UUID organizationId) {
        final Set<String> distinct = new LinkedHashSet<>(courseIds);
        for (String courseId : distinct) {
            if (!CanonicalUuids.isCanonical(courseId)) {
                throw mismatch();
            }
        }
        for (String courseId : distinct) {
            requireInOrganization(courseId, organizationId);
        }
    }

    private void requireInOrganization(final String courseId, final UUID organizationId) {
        final String scope = properties.getCohortScope();
        try {
            final String token = clients.tokens().tokenForOrganization(clients.coursesAudience(), scope,
                    organizationId);
            clients.courses().get()
                    .uri(builder -> builder.path(properties.getCohortPath())
                            .queryParam(OrganizationContext.ORGANIZATION_QUERY_PARAM, organizationId)
                            .build(courseId))
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException rejected) {
            if (rejected.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                throw mismatch();
            }
            if (rejected.getStatusCode().isSameCodeAs(HttpStatus.UNAUTHORIZED)) {
                // A rejected token is not reused for the next export of this organization.
                clients.tokens().invalidateForOrganization(clients.coursesAudience(), scope, organizationId);
            }
            log.warn("Courses answered {} to the check of a course: the report is not accepted",
                    rejected.getStatusCode().value());
            throw unavailable(rejected);
        } catch (RestClientException unavailable) {
            log.warn("Courses is unavailable for the check of a course: {}",
                    unavailable.getClass().getSimpleName());
            throw unavailable(unavailable);
        } catch (ServiceTokenException noToken) {
            log.warn("No service token for the check of a course in Courses");
            throw unavailable(noToken);
        }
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