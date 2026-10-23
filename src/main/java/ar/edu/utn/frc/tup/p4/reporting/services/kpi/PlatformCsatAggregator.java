package ar.edu.utn.frc.tup.p4.reporting.services.kpi;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Builds the platform CSAT view of the ADMIN from the per-course aggregates.
 * Pure: no Spring, no I/O.
 */
public final class PlatformCsatAggregator {

    /** Static rules only: it must not be instantiated. */
    private PlatformCsatAggregator() {
    }

    // Each course follows the course view rules. A course that is not shown
    // stays out of the consolidated: subtracting the shown ones would reveal
    // it. Sorted by id on purpose: ordering by a metric would rank courses.
    // Throws NullPointerException when the list is null, and
    // IllegalArgumentException if PAR-18 is not positive or a course repeats.
    /**
     * Consolidates the shown courses and builds the breakdown by course.
     * @param courses survey aggregate of every course, one per course
     * @param minResponses minimum answers to show values (PAR-18)
     * @return the consolidated KPIs and the breakdown, sorted by course id
     */
    public static PlatformCsatResult aggregate(List<CourseSurveyCounts> courses, int minResponses) {
        Objects.requireNonNull(courses, "courses");
        requireNoRepeatedCourse(courses);
        if (courses.isEmpty()) {
            return new PlatformCsatResult(CsatKpiCalculator.calculate(null, minResponses), List.of());
        }
        List<CourseCsatKpi> byCourse = courses.stream()
                .sorted(Comparator.comparing(CourseSurveyCounts::courseId))
                .map(course -> new CourseCsatKpi(course.courseId(),
                        CsatKpiCalculator.calculate(course.counts(), minResponses)))
                .toList();
        SurveyCounts consolidated = courses.stream()
                .map(CourseSurveyCounts::counts)
                .filter(counts -> counts.responses() >= minResponses && counts.surveyClosed())
                .reduce(new SurveyCounts(0, 0, 0, 0, 0, 0, true),
                        (first, second) -> merge(first, second));
        return new PlatformCsatResult(CsatKpiCalculator.calculate(consolidated, minResponses), byCourse);
    }

    /**
     * Requires every course to appear once.
     *
     * @param courses survey aggregate of every course
     * @throws IllegalArgumentException if a course id is repeated
     */
    private static void requireNoRepeatedCourse(List<CourseSurveyCounts> courses) {
        Set<String> seen = new HashSet<>();
        for (CourseSurveyCounts course : courses) {
            if (!seen.add(course.courseId())) {
                throw new IllegalArgumentException("Course appears more than once: " + course.courseId());
            }
        }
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
                first.surveyClosed() && second.surveyClosed());
    }
}
