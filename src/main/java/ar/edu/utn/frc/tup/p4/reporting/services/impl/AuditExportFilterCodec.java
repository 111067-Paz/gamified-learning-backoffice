package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import ar.edu.utn.frc.tup.p4.administration.services.ReportLimits;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.AuditExportFiltersDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the filters of an audit export, keeps them in the job and reads them
 * back. They are stored with their wire names and ISO-8601 instants, so the
 * column reads like the request did; a filter not sent is not stored.
 */
@Component
@RequiredArgsConstructor
public class AuditExportFilterCodec {

    /** Mapper of the application, which reads the ISO-8601 instants back. */
    private final ObjectMapper objectMapper;

    /** Supplies SYS-05 report period limits when available. */
    private final ObjectProvider<SystemSettingService> settingsProvider;

    // The filters are the ones of GET /audit: they only make sense on the export
    // of that history, and on any other report they would be ignored.
    /**
     * Refuses filters the export cannot apply.
     *
     * @param type type of the export
     * @param filters filters of the request, or null
     * @throws ResponseStatusException 400 on another type or an inverted period
     */
    public void check(final ExportType type, final AuditExportFiltersDto filters) {
        if (filters == null) {
            return;
        }
        if (type != ExportType.PARAMETERS_AUDIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "filters is accepted only for PARAMETERS_AUDIT exports");
        }
        if (filters.getFrom() != null && filters.getTo() != null) {
            if (filters.getFrom().isAfter(filters.getTo())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "filters.from must not be after filters.to");
            }
            validatePeriodLength(filters.getFrom(), filters.getTo());
        }
    }

    /**
     * Turns the filters of the request into the value of the job column.
     *
     * @param filters filters of the request, or null
     * @return the filters by their wire names; null without filters
     */
    public Object toColumn(final AuditExportFiltersDto filters) {
        if (filters == null) {
            return null;
        }
        final Map<String, Object> column = new LinkedHashMap<>();
        putText(column, "resource", filters.getResource());
        putText(column, "actor_id", filters.getActorId());
        if (filters.getEventType() != null && !filters.getEventType().isEmpty()) {
            column.put("event_type", List.copyOf(filters.getEventType()));
        }
        putInstant(column, "from", filters.getFrom());
        putInstant(column, "to", filters.getTo());
        return column;
    }

    /**
     * Reads the filters a job stored.
     *
     * @param column value of the job column, or null
     * @return the filters of the history query; no filter when the job has none
     */
    public AuditHistoryFilter toFilter(final Object column) {
        if (column == null) {
            return AuditHistoryFilter.NONE;
        }
        final AuditExportFiltersDto filters = objectMapper.convertValue(column, AuditExportFiltersDto.class);
        return AuditHistoryFilter.of(filters.getResource(), filters.getActorId(), filters.getEventType(),
                filters.getFrom(), filters.getTo());
    }

    /**
     * Enforces the SYS-05 maximum period length on bounded audit exports.
     *
     * @param from start instant
     * @param to end instant
     */
    private void validatePeriodLength(final Instant from, final Instant to) {
        final SystemSettingService settings = settingsProvider != null ? settingsProvider.getIfAvailable() : null;
        if (settings == null) {
            return;
        }
        final ReportLimits limits = settings.findReportLimits();
        final long days = ChronoUnit.DAYS.between(
                from.atZone(ZoneOffset.UTC).toLocalDate(),
                to.atZone(ZoneOffset.UTC).toLocalDate()) + 1;
        if (days > limits.maxDays()) {
            throw new BusinessRuleViolationException(
                    BackofficeErrorCode.BACKOFFICE_REPORT_PERIOD_TOO_LONG,
                    Map.of("days", days, "max", limits.maxDays()),
                    "The period covers %d days and the maximum is %d".formatted(days, limits.maxDays()));
        }
    }

    private static void putText(final Map<String, Object> column, final String name, final String value) {
        if (StringUtils.hasText(value)) {
            column.put(name, value.trim());
        }
    }

    private static void putInstant(final Map<String, Object> column, final String name, final Instant value) {
        if (value != null) {
            column.put(name, value.toString());
        }
    }
}
