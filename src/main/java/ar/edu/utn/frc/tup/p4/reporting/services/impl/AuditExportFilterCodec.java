package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.AuditExportFiltersDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps the filters of an audit export in the job and reads them back. They
 * are stored with their wire names and the instants in ISO-8601, so the column
 * reads like the request did; a filter that was not sent is not stored.
 */
@Component
@RequiredArgsConstructor
public class AuditExportFilterCodec {

    /** Mapper of the application, which reads the ISO-8601 instants back. */
    private final ObjectMapper objectMapper;

    /**
     * Turns the filters of the request into the value of the job column.
     *
     * @param filters filters of the request, or null
     * @return the filters by their wire names, or null without filters (the column stays empty)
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
