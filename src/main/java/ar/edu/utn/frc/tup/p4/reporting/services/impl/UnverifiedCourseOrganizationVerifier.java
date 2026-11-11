package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.services.CourseOrganizationVerifier;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.Collection;
import java.util.UUID;

/**
 * Verifier of reporting.organization-summary.course-verification=off: it
 * accepts every course and never calls course-service. The report says its
 * courses are not verified. The log carries no identifier.
 */
@Slf4j
@NoArgsConstructor
public class UnverifiedCourseOrganizationVerifier implements CourseOrganizationVerifier {

    /**
     * {@inheritDoc}
     */
    @Override
    public void requireAllInOrganization(final Collection<String> courseIds, final UUID organizationId) {
        log.warn("Courses of an organization summary accepted without verification (mode off): {} course(s)",
                courseIds.size());
    }
}