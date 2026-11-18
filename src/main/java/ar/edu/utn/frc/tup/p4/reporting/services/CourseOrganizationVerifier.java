package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;

import java.util.List;
import java.util.UUID;

/**
 * Port that checks that courses belong to an organization, so a report of
 * that organization never carries the courses of another one, and that
 * tells what the report may print about each of them.
 */
public interface CourseOrganizationVerifier {

    /**
     * Requires every course to belong to the organization (403, or 503).
     * @param courses courses a report names, as the caller sent them
     * @param organizationId organization the report belongs to
     * @return one course per id, in order, with the data the report prints
     */
    List<CourseSummaryItemDto> requireAllInOrganization(
            List<CourseSummaryItemDto> courses, UUID organizationId);

    /**
     * Reads courses no caller listed, as their owner describes them. One the
     * organization cannot resolve prevents the report (409).
     * Other failed reads return 503.
     * @param courseIds courses registered for the organization
     * @param organizationId organization the report belongs to
     * @return the courses found, in order, one per id
     */
    List<CourseSummaryItemDto> readOrganizationCourses(List<String> courseIds, UUID organizationId);
}
