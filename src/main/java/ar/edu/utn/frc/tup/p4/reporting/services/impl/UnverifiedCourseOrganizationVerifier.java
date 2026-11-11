package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.services.CourseOrganizationVerifier;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Verifier of reporting.organization-summary.course-verification=off: it
 * accepts every course as the caller described it and never calls
 * course-service. The report says its courses are not verified. The log
 * carries no identifier.
 */
@Slf4j
@NoArgsConstructor
public class UnverifiedCourseOrganizationVerifier implements CourseOrganizationVerifier {

    /**
     * {@inheritDoc}
     */
    @Override
    public List<CourseSummaryItemDto> requireAllInOrganization(final List<CourseSummaryItemDto> courses,
                                                               final UUID organizationId) {
        log.warn("Courses of an organization summary accepted without verification (mode off): {} course(s)",
                courses.size());
        final Map<String, CourseSummaryItemDto> distinct = new LinkedHashMap<>();
        for (CourseSummaryItemDto course : courses) {
            distinct.putIfAbsent(course.getId(), course);
        }
        return new ArrayList<>(distinct.values());
    }
}
