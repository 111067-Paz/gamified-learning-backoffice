package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.CohortStudentId;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.entities.StudentActivitySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for managing {@link StudentActivitySummary} entities.
 */
@Repository
public interface StudentActivitySummaryRepository extends JpaRepository<StudentActivitySummary, CohortStudentId> {

    /**
     * Finds all student activity summaries for a given course/cohort.
     *
     * @param courseId course identifier
     * @return list of activity summaries
     */
    List<StudentActivitySummary> findByCourseId(String courseId);

    /**
     * Finds a student's activity summary in a specific course/cohort.
     *
     * @param courseId course identifier
     * @param studentId student identifier
     * @return optional containing the activity summary if found
     */
    Optional<StudentActivitySummary> findByCourseIdAndStudentId(String courseId, String studentId);

    /**
     * Finds student activity summaries for a given course filtered by risk level.
     *
     * @param courseId course identifier
     * @param riskLevel academic risk level
     * @return list of activity summaries matching the risk level
     */
    List<StudentActivitySummary> findByCourseIdAndRiskLevel(String courseId, RiskLevel riskLevel);

    /**
     * Counts students in a course matching a specific risk level.
     *
     * @param courseId course identifier
     * @param riskLevel academic risk level
     * @return total count of students with that risk level
     */
    long countByCourseIdAndRiskLevel(String courseId, RiskLevel riskLevel);

    /**
     * Counts total student summaries recorded in a given course/cohort.
     *
     * @param courseId course identifier
     * @return total count of summaries
     */
    long countByCourseId(String courseId);

    /**
     * Courses with at least one activity summary.
     *
     * @return the distinct course identifiers
     */
    @Query("select distinct e.courseId from StudentActivitySummary e")
    List<String> findDistinctCourseIds();

    /**
     * Finds organizations represented by summaries for one course.
     *
     * @param courseId course identifier
     * @return the distinct organization identifiers
     */
    @Query("select distinct e.organizationId from StudentActivitySummary e where e.courseId = :courseId")
    List<UUID> findDistinctOrganizationIdsByCourseId(String courseId);
}
