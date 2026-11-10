package ar.edu.utn.frc.tup.p4.reporting.services;

import java.util.Collection;
import java.util.UUID;

/**
 * Port that checks that courses belong to an organization, so a report of
 * that organization never carries the courses of another one.
 */
public interface CourseOrganizationVerifier {

    /**
     * Requires every course to belong to the organization.
     *
     * @param courseIds identifiers of the courses a report names
     * @param organizationId organization the report belongs to
     * @throws ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException 403
     *         when a course is not of the organization
     * @throws ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException
     *         503 when the owner of the courses cannot be asked
     */
    void requireAllInOrganization(Collection<String> courseIds, UUID organizationId);
}