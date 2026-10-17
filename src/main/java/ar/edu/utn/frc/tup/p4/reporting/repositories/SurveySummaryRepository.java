package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummary;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveySummaryId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository of the survey summaries behind the CSAT KPIs (HU13).
 */
@Repository
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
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

    /**
     * Atomically increments one-star counter for a course and dimension.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @return number of updated rows
     */
    @Modifying
    @Query("UPDATE SurveySummary s SET s.oneStar = s.oneStar + 1 "
            + "WHERE s.courseId = :courseId AND s.dimension = :dimension")
    int incrementOneStar(@Param("courseId") String courseId, @Param("dimension") SurveyDimension dimension);

    /**
     * Atomically increments two-star counter for a course and dimension.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @return number of updated rows
     */
    @Modifying
    @Query("UPDATE SurveySummary s SET s.twoStars = s.twoStars + 1 "
            + "WHERE s.courseId = :courseId AND s.dimension = :dimension")
    int incrementTwoStars(@Param("courseId") String courseId, @Param("dimension") SurveyDimension dimension);

    /**
     * Atomically increments three-star counter for a course and dimension.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @return number of updated rows
     */
    @Modifying
    @Query("UPDATE SurveySummary s SET s.threeStars = s.threeStars + 1 "
            + "WHERE s.courseId = :courseId AND s.dimension = :dimension")
    int incrementThreeStars(@Param("courseId") String courseId, @Param("dimension") SurveyDimension dimension);

    /**
     * Atomically increments four-star counter for a course and dimension.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @return number of updated rows
     */
    @Modifying
    @Query("UPDATE SurveySummary s SET s.fourStars = s.fourStars + 1 "
            + "WHERE s.courseId = :courseId AND s.dimension = :dimension")
    int incrementFourStars(@Param("courseId") String courseId, @Param("dimension") SurveyDimension dimension);

    /**
     * Atomically increments five-star counter for a course and dimension.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @return number of updated rows
     */
    @Modifying
    @Query("UPDATE SurveySummary s SET s.fiveStars = s.fiveStars + 1 "
            + "WHERE s.courseId = :courseId AND s.dimension = :dimension")
    int incrementFiveStars(@Param("courseId") String courseId, @Param("dimension") SurveyDimension dimension);

    /**
     * Atomically increments abstentions counter for a course and dimension.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @return number of updated rows
     */
    @Modifying
    @Query("UPDATE SurveySummary s SET s.abstentions = s.abstentions + 1 "
            + "WHERE s.courseId = :courseId AND s.dimension = :dimension")
    int incrementAbstentions(@Param("courseId") String courseId, @Param("dimension") SurveyDimension dimension);
}
