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

    // A course below the minimum sample is listed as insufficient but left out
    // of the consolidated: otherwise subtracting the visible courses from it
    // would reveal the hidden one. Throws IllegalArgumentException when the
    // minimum is not positive and NullPointerException when the list is null.
    /**
     * Consolidates the courses and builds the breakdown by course.
     * @param courses survey aggregate of every course
     * @param minResponses minimum answers to show values (PAR-18)
     * @return the consolidated KPIs and the breakdown, sorted by course id
     */
    public static PlatformCsatResult aggregate(List<CourseSurveyCounts> courses, int minResponses) {
        Objects.requireNonNull(courses, "courses");
        CsatKpiCalculator.requirePositiveMinimum(minResponses);
        if (courses.isEmpty()) {
            return new PlatformCsatResult(CsatKpiCalculator.calculate(null, minResponses, KpiViewer.ADMIN),
                    List.of());
        }
        // Sorted by id on purpose: ordering by a metric would be a ranking of courses.
        List<CourseCsatKpi> byCourse = courses.stream()
                .sorted(Comparator.comparing(CourseSurveyCounts::courseId))
                .map(course -> new CourseCsatKpi(course.courseId(),
                        CsatKpiCalculator.calculate(course.counts(), minResponses, KpiViewer.ADMIN)))
                .toList();
        SurveyCounts consolidated = courses.stream()
                .map(CourseSurveyCounts::counts)
                .filter(counts -> counts.responses() >= minResponses)
                .reduce(new SurveyCounts(0, 0, 0, 0, 0, 0, true), PlatformCsatAggregator::merge);
        return new PlatformCsatResult(
                CsatKpiCalculator.calculate(consolidated, minResponses, KpiViewer.ADMIN), byCourse);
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
