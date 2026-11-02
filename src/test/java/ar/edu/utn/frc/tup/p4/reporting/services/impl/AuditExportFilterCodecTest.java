package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import ar.edu.utn.frc.tup.p4.administration.services.ReportLimits;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.AuditExportFiltersDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("AuditExportFilterCodec")
class AuditExportFilterCodecTest {

    private static final Instant FROM = Instant.parse("2026-10-15T03:00:00Z");
    private static final Instant TO = Instant.parse("2026-10-23T02:59:00Z");

    /** Same configuration as the application mapper (MappersConfig). */
    private final AuditExportFilterCodec codec =
            new AuditExportFilterCodec(new ObjectMapper().registerModule(new JavaTimeModule()), null);

    @Test
    @DisplayName("toColumn without filters leaves the column empty")
    void toColumn_null_returnsNull() {
        // GIVEN / WHEN / THEN
        assertThat(codec.toColumn(null)).isNull();
    }

    @Test
    @DisplayName("toColumn keeps the filters by their wire names, trimmed, with ISO-8601 instants")
    void toColumn_everyFilter_usesWireNamesAndIsoInstants() {
        // GIVEN
        AuditExportFiltersDto filters = AuditExportFiltersDto.builder()
                .resource(" PAR-13 ")
                .actorId("usr-1")
                .eventType(List.of("PARAMETER_CHANGED"))
                .from(FROM)
                .to(TO)
                .build();

        // WHEN
        Object column = codec.toColumn(filters);

        // THEN
        assertThat(column).isEqualTo(Map.of(
                "resource", "PAR-13",
                "actor_id", "usr-1",
                "event_type", List.of("PARAMETER_CHANGED"),
                "from", "2026-10-15T03:00:00Z",
                "to", "2026-10-23T02:59:00Z"));
    }

    @Test
    @DisplayName("toColumn leaves out the filters that were not sent or are blank")
    void toColumn_missingAndBlankFilters_areLeftOut() {
        // GIVEN
        AuditExportFiltersDto filters = AuditExportFiltersDto.builder()
                .resource("   ")
                .eventType(List.of())
                .to(TO)
                .build();

        // WHEN
        Object column = codec.toColumn(filters);

        // THEN
        assertThat(column).isEqualTo(Map.of("to", "2026-10-23T02:59:00Z"));
    }

    @Test
    @DisplayName("toFilter of an empty column is no filter at all")
    void toFilter_null_returnsNone() {
        // GIVEN / WHEN / THEN
        assertThat(codec.toFilter(null)).isEqualTo(AuditHistoryFilter.NONE);
    }

    @Test
    @DisplayName("toFilter reads back what toColumn stored")
    void toFilter_storedColumn_givesTheSameFilters() {
        // GIVEN a column as the job stores it
        Object column = codec.toColumn(AuditExportFiltersDto.builder()
                .resource("PAR-13")
                .actorId("usr-1")
                .eventType(List.of("PARAMETER_CHANGED", "PARAMETER_DEFINITION_CREATED"))
                .from(FROM)
                .to(TO)
                .build());

        // WHEN
        AuditHistoryFilter filter = codec.toFilter(column);

        // THEN
        assertThat(filter.resource()).isEqualTo("PAR-13");
        assertThat(filter.actorId()).isEqualTo("usr-1");
        assertThat(filter.eventTypes()).containsExactlyInAnyOrder("PARAMETER_CHANGED", "PARAMETER_DEFINITION_CREATED");
        assertThat(filter.from()).isEqualTo(FROM);
        assertThat(filter.to()).isEqualTo(TO);
    }

    @Test
    @DisplayName("check rejects a period longer than SYS-05 max_days with BACKOFFICE_REPORT_PERIOD_TOO_LONG")
    @SuppressWarnings("unchecked")
    void check_periodLongerThanMaxDays_throwsPeriodTooLong() {
        // GIVEN
        SystemSettingService settings = mock(SystemSettingService.class);
        when(settings.findReportLimits()).thenReturn(new ReportLimits(7, 30, 60));
        ObjectProvider<SystemSettingService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(settings);
        AuditExportFilterCodec codecWithSettings = new AuditExportFilterCodec(
                new ObjectMapper().registerModule(new JavaTimeModule()), provider);
        AuditExportFiltersDto filters = AuditExportFiltersDto.builder()
                .from(Instant.parse("2026-01-01T00:00:00Z"))
                .to(Instant.parse("2026-04-01T23:59:59Z"))
                .build();

        // WHEN
        BusinessRuleViolationException error = assertThrows(
                BusinessRuleViolationException.class,
                () -> codecWithSettings.check(ExportType.PARAMETERS_AUDIT, filters));

        // THEN
        assertEquals(BackofficeErrorCode.BACKOFFICE_REPORT_PERIOD_TOO_LONG, error.getErrorCode());
    }
}
