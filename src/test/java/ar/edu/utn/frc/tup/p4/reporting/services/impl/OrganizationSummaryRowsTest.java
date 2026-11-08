package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.OrganizationSummaryFiltersDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrganizationSummaryRowsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 7);
    private static final LocalDate FROM = LocalDate.of(2026, 10, 8);
    private static final LocalDate TO = LocalDate.of(2026, 11, 7);

    @Test
    @DisplayName("select_keepsCoursesStartingOrEndingInside_dropsTheRest")
    void select_keepsCoursesStartingOrEndingInside_dropsTheRest() {
        final CourseSummaryItemDto startsInside = course("a", LocalDate.of(2026, 10, 20), LocalDate.of(2026, 12, 1));
        final CourseSummaryItemDto endsInside = course("b", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 10, 8));
        final CourseSummaryItemDto outside = course("c", LocalDate.of(2026, 3, 1), LocalDate.of(2026, 9, 30));

        final List<CourseSummaryItemDto> selected = OrganizationSummaryRows.select(filters(startsInside, endsInside, outside));

        assertEquals(List.of("a", "b"), selected.stream().map(CourseSummaryItemDto::getId).toList());
    }

    @Test
    @DisplayName("select_sortsByLatestStartFirst")
    void select_sortsByLatestStartFirst() {
        final CourseSummaryItemDto older = course("old", LocalDate.of(2026, 10, 9), null);
        final CourseSummaryItemDto newer = course("new", LocalDate.of(2026, 10, 30), null);

        final List<CourseSummaryItemDto> selected = OrganizationSummaryRows.select(filters(older, newer));

        assertEquals(List.of("new", "old"), selected.stream().map(CourseSummaryItemDto::getId).toList());
    }

    @Test
    @DisplayName("validate_acceptsPeriodOfExactly366Days")
    void validate_acceptsPeriodOfExactly366Days() {
        final OrganizationSummaryFiltersDto filters = filters(course("a", FROM, null));
        filters.setFrom(TO.minusDays(365));
        filters.setTo(TO);

        OrganizationSummaryRows.validate(filters, TODAY);
    }

    @Test
    @DisplayName("validate_rejectsPeriodOver366Days")
    void validate_rejectsPeriodOver366Days() {
        final OrganizationSummaryFiltersDto filters = filters(course("a", FROM, null));
        filters.setFrom(TO.minusDays(366));
        filters.setTo(TO);

        assertThrows(ResponseStatusException.class, () -> OrganizationSummaryRows.validate(filters, TODAY));
    }

    @Test
    @DisplayName("validate_rejectsInvertedPeriod")
    void validate_rejectsInvertedPeriod() {
        final OrganizationSummaryFiltersDto filters = filters(course("a", FROM, null));
        filters.setFrom(TO);
        filters.setTo(FROM);

        assertThrows(ResponseStatusException.class, () -> OrganizationSummaryRows.validate(filters, TODAY));
    }

    @Test
    @DisplayName("validate_rejectsFuturePeriodEnd")
    void validate_rejectsFuturePeriodEnd() {
        final OrganizationSummaryFiltersDto filters = filters(course("a", FROM, null));
        filters.setTo(TODAY.plusDays(1));

        assertThrows(ResponseStatusException.class, () -> OrganizationSummaryRows.validate(filters, TODAY));
    }

    @Test
    @DisplayName("validate_rejectsMoreThan200Courses")
    void validate_rejectsMoreThan200Courses() {
        final List<CourseSummaryItemDto> courses = new ArrayList<>();
        for (int index = 0; index <= OrganizationSummaryFiltersDto.MAX_COURSES; index++) {
            courses.add(course("id-" + index, FROM, null));
        }
        final OrganizationSummaryFiltersDto filters = OrganizationSummaryFiltersDto.builder()
                .from(FROM).to(TO).courses(courses).build();

        assertThrows(ResponseStatusException.class, () -> OrganizationSummaryRows.validate(filters, TODAY));
    }

    @Test
    @DisplayName("toRows_formatsDatesAndStatusInSpanish")
    void toRows_formatsDatesAndStatusInSpanish() {
        final CourseSummaryItemDto active = CourseSummaryItemDto.builder()
                .id("a").name("Programación IV").cohort("2026-P4-A").status("ACTIVE")
                .startDate(LocalDate.of(2026, 3, 10)).endDate(LocalDate.of(2026, 12, 15)).build();

        final List<List<String>> rows = OrganizationSummaryRows.toRows(List.of(active));

        assertEquals(List.of("Programación IV", "2026-P4-A", "Activo", "10/03/2026", "15/12/2026"), rows.get(0));
    }

    @Test
    @DisplayName("column_roundTripKeepsPeriodAndCourses")
    void column_roundTripKeepsPeriodAndCourses() {
        final OrganizationSummaryFiltersDto original = filters(
                CourseSummaryItemDto.builder().id("a").name("Bases de Datos").cohort(null).status("ARCHIVED")
                        .startDate(LocalDate.of(2026, 10, 9)).endDate(null).build());

        final Map<String, Object> column = OrganizationSummaryRows.toColumn(original);
        final OrganizationSummaryFiltersDto restored = OrganizationSummaryRows.fromColumn(column);

        assertEquals(FROM, restored.getFrom());
        assertEquals(TO, restored.getTo());
        assertEquals(1, restored.getCourses().size());
        assertEquals("a", restored.getCourses().get(0).getId());
        assertEquals(LocalDate.of(2026, 10, 9), restored.getCourses().get(0).getStartDate());
        assertTrue(restored.getCourses().get(0).getEndDate() == null);
    }

    private static OrganizationSummaryFiltersDto filters(final CourseSummaryItemDto... courses) {
        return OrganizationSummaryFiltersDto.builder().from(FROM).to(TO).courses(List.of(courses)).build();
    }

    private static CourseSummaryItemDto course(final String id, final LocalDate start, final LocalDate end) {
        return CourseSummaryItemDto.builder().id(id).name("Curso " + id).cohort("C-" + id).status("ACTIVE")
                .startDate(start).endDate(end).build();
    }
}
