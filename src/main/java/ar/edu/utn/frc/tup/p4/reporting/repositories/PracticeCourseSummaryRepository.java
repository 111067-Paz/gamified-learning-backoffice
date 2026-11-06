package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.reporting.entities.PracticeCourseSummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data JPA repository of the attempt counts of each course, as
 * Practicals (T05) answers them.
 */
@Repository
public interface PracticeCourseSummaryRepository extends JpaRepository<PracticeCourseSummary, String> {

    /**
     * Lists the counts of every course of the scope, for the platform view.
     * Sorted by course id: ordering by a count would rank the courses.
     *
     * @return the counts, empty when no course was refreshed
     */
    List<PracticeCourseSummary> findAllByOrderByCourseIdAsc();
}
