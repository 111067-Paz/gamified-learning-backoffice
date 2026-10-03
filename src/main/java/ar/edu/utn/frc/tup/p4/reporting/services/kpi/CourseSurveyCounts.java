package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import java.util.Objects;

/**
 * Survey aggregate of one course, tagged with the course.
 *
 * @param courseId course the aggregate belongs to
 * @param counts the survey aggregate
 */
public record CourseSurveyCounts(String courseId, SurveyCounts counts) {

    /**
     * Requires both components: the platform view sorts and filters on them.
     *
     * @throws NullPointerException if the course id or the counts are null
     */
    public CourseSurveyCounts {
        Objects.requireNonNull(courseId, "courseId");
        Objects.requireNonNull(counts, "counts");
    }
}
