package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummaryId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository of the survey summaries behind the CSAT KPIs (HU13).
 */
@Repository
public interface SurveySummaryRepository extends JpaRepository<SurveySummary, SurveySummaryId> {

    /**
     * Finds the summary of one course for one dimension.
     *
     * @param courseId course identifier
     * @param dimension what the survey asks about
     * @return the summary, empty when T02 delivered none
     */
    Optional<SurveySummary> findByCourseIdAndDimension(String courseId, SurveyDimension dimension);

    /**
     * Lists the summaries of every course for one dimension, for the platform
     * view. Sorted by course id: ordering by a metric would rank the courses.
     *
     * @param dimension what the survey asks about
     * @return the summaries, empty when no course has one
     */
    List<SurveySummary> findByDimensionOrderByCourseIdAsc(SurveyDimension dimension);
}
