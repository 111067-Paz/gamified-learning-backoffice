package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException;
import ar.edu.utn.frc.tup.p4.reporting.services.CourseOrganizationVerifier;
import lombok.NoArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.UUID;

/**
 * Verifier used while reporting.export.names-enabled is off: there is no
 * client of course-service, so nothing can be proven and it fails closed.
 * On, {@link CohortCourseOrganizationVerifier} takes its place.
 */
@Component
@NoArgsConstructor
public class UnavailableCourseOrganizationVerifier implements CourseOrganizationVerifier {

    /**
     * {@inheritDoc}
     */
    @Override
    public void requireAllInOrganization(final Collection<String> courseIds, final UUID organizationId) {
        throw new ExternalServiceUnavailableException("course-service",
                "The courses cannot be verified: the course-service client is not enabled", null);
    }
}