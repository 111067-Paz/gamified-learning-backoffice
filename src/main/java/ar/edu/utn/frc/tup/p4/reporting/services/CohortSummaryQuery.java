package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.CohortRosterDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;

import java.util.List;
import java.util.Optional;

/**
 * Query port for cohort student rosters and academic risk summaries.
 */
public interface CohortSummaryQuery {

    /**
     * Gets all student activity summaries for a given course/cohort.
     *
     * @param courseId course identifier
     * @return list of student activity summaries, never null
     */
    List<StudentActivitySummaryDto> getCohortSummary(String courseId);

    /**
     * Gets the student activity summaries of every course of the platform: one per
     * enrollment, so a student enrolled in two courses appears twice. They come ordered by
     * course and student. The caller applies the {@code ALL} report scope first: without it,
     * RLS lets no row through.
     *
     * @return list of student activity summaries, never null
     */
    List<StudentActivitySummaryDto> getPlatformSummary();

    /**
     * Gets a single student activity summary in a specific course.
     *
     * @param courseId course identifier
     * @param studentId student identifier
     * @return optional containing the student activity summary if found
     */
    Optional<StudentActivitySummaryDto> getStudentSummary(String courseId, String studentId);

    /**
     * Gets student activity summaries for a course filtered by academic risk level.
     *
     * @param courseId course identifier
     * @param riskLevel risk level filter (GREEN, YELLOW, RED)
     * @return list of matching student activity summaries, never null
     */
    List<StudentActivitySummaryDto> getCohortSummaryByRiskLevel(String courseId, RiskLevel riskLevel);

    /**
     * Gets all enrolled students in a course roster.
     *
     * @param courseId course identifier
     * @return list of enrolled students in the roster, never null
     */
    List<CohortRosterDto> getCohortRoster(String courseId);

    /**
     * Checks if a student is officially enrolled in the course roster.
     *
     * @param courseId course identifier
     * @param studentId student identifier
     * @return true if student is enrolled, false otherwise
     */
    boolean isStudentEnrolled(String courseId, String studentId);
}
