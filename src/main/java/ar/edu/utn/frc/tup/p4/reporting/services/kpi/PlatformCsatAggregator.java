package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Builds the platform CSAT view of the ADMIN from the per-course aggregates.
 * Pure: no Spring, no I/O.
 */
public final class PlatformCsatAggregator {

    /** Static rules only: it must not be instantiated. */
    private PlatformCsatAggregator() {
    }

    // The ADMIN sees every course, so the consolidated adds them all. The
    // breakdown is sorted by id on purpose: ordering it by a metric would be a
    // ranking of courses. Throws NullPointerException when the list is null.
    /**
     * Consolidates every course and builds the breakdown by course.
     * @param courses survey aggregate of every course
     * @return the consolidated KPIs and the breakdown, sorted by course id
     */
    public static PlatformCsatResult aggregate(List<CourseSurveyCounts> courses) {
        Objects.requireNonNull(courses, "courses");
        if (courses.isEmpty()) {
            return new PlatformCsatResult(CsatKpiCalculator.forAdmin(null), List.of());
        }
        List<CourseCsatKpi> byCourse = courses.stream()
                .sorted(Comparator.comparing(CourseSurveyCounts::courseId))
                .map(course -> new CourseCsatKpi(course.courseId(),
                        CsatKpiCalculator.forAdmin(course.counts())))
                .toList();
        SurveyCounts consolidated = courses.stream()
                .map(CourseSurveyCounts::counts)
                .reduce(new SurveyCounts(0, 0, 0, 0, 0, 0, true), PlatformCsatAggregator::merge);
        return new PlatformCsatResult(CsatKpiCalculator.forAdmin(consolidated), byCourse);
    }

    /**
     * Adds two survey aggregates.
     *
     * @param first one aggregate
     * @param second another aggregate
     * @return the aggregate with the counts added, closed only if both are closed
     */
    private static SurveyCounts merge(SurveyCounts first, SurveyCounts second) {
        return new SurveyCounts(first.oneStar() + second.oneStar(), first.twoStars() + second.twoStars(),
                first.threeStars() + second.threeStars(), first.fourStars() + second.fourStars(),
                first.fiveStars() + second.fiveStars(), first.abstentions() + second.abstentions(),
                first.courseClosed() && second.courseClosed());
    }
}
