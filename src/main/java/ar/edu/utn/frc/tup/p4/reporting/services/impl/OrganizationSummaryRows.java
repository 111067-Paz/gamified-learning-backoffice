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
import java.util.List;

/**
 * Rules of an ORGANIZATION_SUMMARY export: checks the period and courses,
 * selects the courses inside the period and prints them. Pure functions,
 * so the worker reads the rows the request was checked with.
 */
public final class OrganizationSummaryRows {

    /** Headers of the course table, in Spanish like the rest of the reports. */
    public static final List<String> HEADERS = List.of("Curso", "Cohorte", "Estado", "Inicio", "Fin");

    /** Time zone in which the period days are read. */
    public static final ZoneId ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    /** Format of the days printed in the table. */
    private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private OrganizationSummaryRows() {
    }

    /**
     * Refuses a period or a course list the summary cannot print.
     *
     * @param filters period and courses of the request
     * @param today the current day in {@link #ZONE}
     * @throws ResponseStatusException 400 for an invalid period or course list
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
        return value == null ? "" : value.format(DAY_FORMAT);
    }

    private static String nullToEmpty(final String value) {
        return value == null ? "" : value;
    }

    private static ResponseStatusException badRequest(final String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
