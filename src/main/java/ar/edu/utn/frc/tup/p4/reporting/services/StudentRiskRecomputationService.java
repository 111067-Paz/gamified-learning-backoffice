package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Application service for calculating and updating academic risk levels of students in cohorts.
 */
public interface StudentRiskRecomputationService {

    /**
     * Recomputes the academic risk level for a single student in a course.
     *
     * @param courseId course identifier
     * @param studentId student identifier
     * @param now reference evaluation instant (null defaults to UTC now)
     * @return updated student activity summary DTO
     */
    StudentActivitySummaryDto recomputeStudentRisk(String courseId, String studentId, OffsetDateTime now);

    /**
     * Recomputes academic risk levels for all students in a given course/cohort.
     *
     * @param courseId course identifier
     * @param now reference evaluation instant (null defaults to UTC now)
     * @return list of updated student activity summary DTOs
     */
    List<StudentActivitySummaryDto> recomputeCourseRisk(String courseId, OffsetDateTime now);
}
