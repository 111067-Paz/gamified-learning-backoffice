package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.OrganizationSummaryFiltersDto;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rules of an ORGANIZATION_SUMMARY export: it checks the period and the courses the caller sent,
 * selects the courses that fall in the period, prints them and keeps them in the job column.
 * Pure functions, so the job worker reads the same rows the request was checked with.
 */
public final class OrganizationSummaryRows {

    /** Headers of the course table, in Spanish like the rest of the reports. */
    public static final List<String> HEADERS = List.of("Curso", "Cohorte", "Estado", "Inicio", "Fin");

    /** Time zone in which the period days are read. */
    public static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    /** Format of the days printed in the table. */
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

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

    private OrganizationSummaryRows() {
    }

    /**
     * Refuses a period or a course list the summary cannot print.
     *
     * @param filters period and courses of the request
     * @param today the current day in {@link #ZONE}
     * @throws ResponseStatusException 400 for a period out of range, an inverted or future period,
     *                                 too many courses or a course with inverted dates
     */
    public static void validate(final OrganizationSummaryFiltersDto filters, final LocalDate today) {
        if (filters.getFrom() == null || filters.getTo() == null) {
            throw badRequest("period.from and period.to are mandatory");
        }
        if (filters.getFrom().isAfter(filters.getTo())) {
            throw badRequest("period.from must not be after period.to");
        }
        if (ChronoUnit.DAYS.between(filters.getFrom(), filters.getTo()) + 1 > OrganizationSummaryFiltersDto.MAX_PERIOD_DAYS) {
            throw badRequest("period must not cover more than 366 days");
        }
        if (filters.getTo().isAfter(today)) {
            throw badRequest("period.to must not be in the future");
        }
        final List<CourseSummaryItemDto> courses = coursesOf(filters);
        if (courses.size() > OrganizationSummaryFiltersDto.MAX_COURSES) {
            throw badRequest("courses must have at most 200 items");
        }
        for (final CourseSummaryItemDto course : courses) {
            if (course == null) {
                throw badRequest("courses must not contain empty items");
            }
            if (course.getStartDate() != null && course.getEndDate() != null
                    && course.getStartDate().isAfter(course.getEndDate())) {
                throw badRequest("courses[].start_date must not be after courses[].end_date");
            }
        }
    }

    /**
     * Selects the courses that start or end inside the period, the latest start first.
     *
     * @param filters period and courses, already validated
     * @return the courses to print; may be empty
     */
    public static List<CourseSummaryItemDto> select(final OrganizationSummaryFiltersDto filters) {
        final List<CourseSummaryItemDto> selected = new ArrayList<>();
        for (final CourseSummaryItemDto course : coursesOf(filters)) {
            if (course != null && (inPeriod(course.getStartDate(), filters)
                    || inPeriod(course.getEndDate(), filters))) {
                selected.add(course);
            }
        }
        selected.sort(Comparator.comparing(CourseSummaryItemDto::getStartDate,
                Comparator.nullsLast(Comparator.<LocalDate>reverseOrder())));
        return selected;
    }

    /**
     * Turns the selected courses into the cells of the course table.
     *
     * @param courses courses already selected
     * @return one row per course, in the order of {@link #HEADERS}
     */
    public static List<List<String>> toRows(final List<CourseSummaryItemDto> courses) {
        final List<List<String>> rows = new ArrayList<>();
        for (final CourseSummaryItemDto course : courses) {
            rows.add(List.of(
                    nullToEmpty(course.getName()),
                    nullToEmpty(course.getCohort()),
                    statusLabel(course.getStatus()),
                    day(course.getStartDate()),
                    day(course.getEndDate())));
        }
        return rows;
    }

    /**
     * Keeps the period and the courses in the job column, with their wire names.
     *
     * @param filters period and courses, already validated
     * @return a map that {@link #fromColumn} reads back
     */
    public static Map<String, Object> toColumn(final OrganizationSummaryFiltersDto filters) {
        final Map<String, Object> column = new LinkedHashMap<>();
        column.put(FROM, filters.getFrom().toString());
        column.put(TO, filters.getTo().toString());
        final List<Map<String, Object>> courses = new ArrayList<>();
        for (final CourseSummaryItemDto course : coursesOf(filters)) {
            final Map<String, Object> item = new LinkedHashMap<>();
            item.put(ID, course.getId());
            item.put(NAME, course.getName());
            putIfPresent(item, COHORT, course.getCohort());
            putIfPresent(item, STATUS, course.getStatus());
            putIfPresent(item, START, course.getStartDate() == null ? null : course.getStartDate().toString());
            putIfPresent(item, END, course.getEndDate() == null ? null : course.getEndDate().toString());
            courses.add(item);
        }
        column.put(COURSES, courses);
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
                    courses.add(CourseSummaryItemDto.builder()
                            .id(text(course, ID))
                            .name(text(course, NAME))
                            .cohort(text(course, COHORT))
                            .status(text(course, STATUS))
                            .startDate(date(course, START))
                            .endDate(date(course, END))
                            .build());
                }
            }
        }
        return OrganizationSummaryFiltersDto.builder()
                .from(date(map, FROM))
                .to(date(map, TO))
                .courses(courses)
                .build();
    }

    private static List<CourseSummaryItemDto> coursesOf(final OrganizationSummaryFiltersDto filters) {
        return filters.getCourses() == null ? List.of() : filters.getCourses();
    }

    private static boolean inPeriod(final LocalDate day, final OrganizationSummaryFiltersDto filters) {
        return day != null && !day.isBefore(filters.getFrom()) && !day.isAfter(filters.getTo());
    }

    private static String statusLabel(final String status) {
        if (status == null) {
            return "";
        }
        return switch (status) {
            case "ACTIVE" -> "Activo";
            case "DRAFT" -> "Borrador";
            case "ARCHIVED" -> "Archivado";
            default -> "";
        };
    }

    private static String day(final LocalDate value) {
        return value == null ? "" : value.format(DAY);
    }

    private static String nullToEmpty(final String value) {
        return value == null ? "" : value;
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

    private static ResponseStatusException badRequest(final String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
