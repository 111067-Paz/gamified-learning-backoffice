package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.OrganizationSummaryFiltersDto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Stores the period and courses of an ORGANIZATION_SUMMARY in the job
 * column, with their wire names, and reads them back.
 */
public final class OrganizationSummaryColumn {

    /** Filter key of the first day of the period. */
    private static final String FROM = "from";
    /** Filter key of the last day of the period. */
    private static final String TO = "to";
    /** Filter key of the selected courses. */
    private static final String COURSES = "courses";
    /** Course key of the cohort identifier. */
    private static final String ID = "id";
    /** Course key of the course name. */
    private static final String NAME = "name";
    /** Course key of the cohort label. */
    private static final String COHORT = "cohort";
    /** Course key of the lifecycle status. */
    private static final String STATUS = "status";
    /** Course key of the planned start date. */
    private static final String START = "start_date";
    /** Course key of the planned end date. */
    private static final String END = "end_date";

    private OrganizationSummaryColumn() {
    }

    /**
     * Keeps the period and the courses in the job column.
     *
     * @param filters period and courses, already validated
     * @return a map that {@link #fromColumn} reads back
     */
    public static Map<String, Object> toColumn(final OrganizationSummaryFiltersDto filters) {
        final Map<String, Object> column = new LinkedHashMap<>();
        column.put(FROM, filters.getFrom().toString());
        column.put(TO, filters.getTo().toString());
        final List<CourseSummaryItemDto> courses = filters.getCourses() == null ? List.of() : filters.getCourses();
        column.put(COURSES, courses.stream().map(OrganizationSummaryColumn::toItem)
                .collect(Collectors.toCollection(ArrayList::new)));
        return column;
    }

    /**
     * Reads the period and the courses a job stored.
     *
     * @param column value of the job column
     * @return the period and the courses
     * @throws IllegalStateException when the column does not hold a summary
     */
    public static OrganizationSummaryFiltersDto fromColumn(final Object column) {
        if (!(column instanceof Map<?, ?> map)) {
            throw new IllegalStateException("organization summary job has no filters");
        }
        final List<CourseSummaryItemDto> courses = new ArrayList<>();
        final Object stored = map.get(COURSES);
        if (stored instanceof List<?> items) {
            for (final Object item : items) {
                if (item instanceof Map<?, ?> course) {
                    courses.add(fromItem(course));
                }
            }
        }
        return OrganizationSummaryFiltersDto.builder()
                .from(date(map, FROM))
                .to(date(map, TO))
                .courses(courses)
                .build();
    }

    private static Map<String, Object> toItem(final CourseSummaryItemDto course) {
        final Map<String, Object> item = new LinkedHashMap<>();
        item.put(ID, course.getId());
        item.put(NAME, course.getName());
        putIfPresent(item, COHORT, course.getCohort());
        putIfPresent(item, STATUS, course.getStatus());
        putIfPresent(item, START, course.getStartDate() == null ? null : course.getStartDate().toString());
        putIfPresent(item, END, course.getEndDate() == null ? null : course.getEndDate().toString());
        return item;
    }

    private static CourseSummaryItemDto fromItem(final Map<?, ?> course) {
        return CourseSummaryItemDto.builder()
                .id(text(course, ID))
                .name(text(course, NAME))
                .cohort(text(course, COHORT))
                .status(text(course, STATUS))
                .startDate(date(course, START))
                .endDate(date(course, END))
                .build();
    }

    private static void putIfPresent(final Map<String, Object> target, final String key, final String value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static String text(final Map<?, ?> source, final String key) {
        final Object value = source.get(key);
        return value == null ? null : value.toString();
    }

    private static LocalDate date(final Map<?, ?> source, final String key) {
        final String value = text(source, key);
        return value == null || value.isBlank() ? null : LocalDate.parse(value);
    }
}
