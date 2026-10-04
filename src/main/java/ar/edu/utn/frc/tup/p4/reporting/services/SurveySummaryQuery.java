package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.services.kpi.CourseSurveyCounts;
import ar.edu.utn.frc.tup.p4.reporting.services.kpi.SurveyCounts;

import java.util.List;
import java.util.Optional;

/**
 * Reads the survey counts behind the CSAT KPIs (HU13) inside the scope of the
 * caller. Each method resolves the scope first, so a caller without access
 * never reaches the table.
 */
public interface SurveySummaryQuery {

    /**
     * Reads the course survey of one course. Throws {@code AccessDeniedException}
     * (403) when the caller may not read the course.
     *
     * @param courseId course identifier, not blank
     * @return the counts, empty when T02 delivered none
     */
    Optional<SurveyCounts> findCourseCounts(String courseId);

    /**
     * Reads the course survey of every course, sorted by course id. Reserved
     * to the ADMIN ({@code AccessDeniedException} otherwise): ordering by a
     * metric would rank the courses.
     *
     * @return one entry per course, empty when no course has a summary
     */
    List<CourseSurveyCounts> findPlatformCounts();
}
