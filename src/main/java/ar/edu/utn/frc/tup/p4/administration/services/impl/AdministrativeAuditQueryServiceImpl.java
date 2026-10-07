package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OffsetLimitRequest;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Serves GET /audit from the global parameter history (FX-03). Every row of
 * the history is one PARAMETER_CHANGED action, seeds included. Instants are
 * read as UTC, the zone the service runs in.
 */
@Service
@RequiredArgsConstructor
public class AdministrativeAuditQueryServiceImpl implements AdministrativeAuditQueryService {

    /** Name of this service as the source of its audit entries. */
    public static final String SOURCE = "backoffice-service";

    /** Page size when the query does not set one. */
    static final int DEFAULT_LIMIT = 50;

    /** Newest change first; version and id keep the order stable. */
    private static final Sort NEWEST_FIRST = Sort.by(
            Sort.Order.desc("updatedAt"), Sort.Order.desc("version"), Sort.Order.desc("id"));

    /** History of every version of the global parameters. */
    private final GlobalParameterHistoryRepository historyRepository;

    /**
     * Reads one page of the administrative audit, newest first.
     *
     * @param query optional filters and offset/limit pagination
     * @return page with items, total and next offset
     */
    @Override
    @Transactional(readOnly = true)
    public AuditPageDto findAuditEvents(AuditQueryDto query) {
        AuditQueryDto effectiveQuery = query == null ? AuditQueryDto.builder().build() : query;
        if (StringUtils.hasText(effectiveQuery.getEventType())
                && !AuditActions.PARAMETER_CHANGED.equals(effectiveQuery.getEventType().trim())) {
            // The history only holds parameter changes: any other action has no rows.
            return AuditPageDto.builder().items(List.of()).total(0L).nextOffset(null).build();
        }
        int limit = normalizeLimit(effectiveQuery.getLimit());
        int offset = normalizeOffset(effectiveQuery.getOffset());
        Page<GlobalParameterHistory> page = historyRepository.findAll(
                filtersOf(effectiveQuery), new OffsetLimitRequest(offset, limit, NEWEST_FIRST));
        List<AuditEntryDto> items = page.getContent().stream().map(this::toEntry).toList();
        long nextOffset = (long) offset + items.size();
        return AuditPageDto.builder()
                .items(items)
                .total(page.getTotalElements())
                .nextOffset(nextOffset < page.getTotalElements() ? (int) nextOffset : null)
                .build();
    }

    /**
     * Builds the AND of the filters the query sets.
     *
     * @param query filters of the query
     * @return the combined specification, unrestricted without filters
     */
    private Specification<GlobalParameterHistory> filtersOf(AuditQueryDto query) {
        List<Specification<GlobalParameterHistory>> filters = new ArrayList<>();
        if (StringUtils.hasText(query.getResource())) {
            String resource = query.getResource().trim();
            filters.add((root, criteria, builder) -> builder.equal(root.get("paramKey"), resource));
        }
        if (StringUtils.hasText(query.getActorId())) {
            String actorId = query.getActorId().trim();
            filters.add((root, criteria, builder) -> builder.equal(root.get("updatedBy"), actorId));
        }
        if (query.getFrom() != null) {
            LocalDateTime from = toUtc(query.getFrom());
            filters.add((root, criteria, builder) -> builder.greaterThanOrEqualTo(root.get("updatedAt"), from));
        }
        if (query.getTo() != null) {
            LocalDateTime to = toUtc(query.getTo());
            filters.add((root, criteria, builder) -> builder.lessThanOrEqualTo(root.get("updatedAt"), to));
        }
        return Specification.allOf(filters);
    }

    /**
     * Maps one history row to the audit entry the front reads.
     *
     * @param row version of a global parameter
     * @return the PARAMETER_CHANGED entry of that version
     */
    private AuditEntryDto toEntry(GlobalParameterHistory row) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("resource", row.getParamKey());
        payload.put("version", row.getVersion());
        payload.put("reason", row.getReason());
        payload.put("value", row.getValue());
        return AuditEntryDto.builder()
                .eventId(row.getId() == null ? null : row.getId().toString())
                .eventType(AuditActions.PARAMETER_CHANGED)
                .occurredAt(row.getUpdatedAt() == null
                        ? null : row.getUpdatedAt().toInstant(ZoneOffset.UTC).toString())
                .actorId(row.getUpdatedBy())
                .source(SOURCE)
                .payload(payload)
                .build();
    }

    /**
     * Converts a filter instant to the zone the history is written in.
     *
     * @param instant instant of the filter
     * @return the same instant as a UTC local date-time
     */
    private static LocalDateTime toUtc(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    /**
     * Keeps the page size inside the range GET /audit accepts.
     *
     * @param limit requested page size
     * @return page size between the bounds of AuditQueryDto
     */
    private static int normalizeLimit(Integer limit) {
        if (limit == null || limit < AuditQueryDto.MIN_LIMIT) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, AuditQueryDto.MAX_LIMIT);
    }

    /**
     * Discards negative or missing offsets.
     *
     * @param offset requested offset
     * @return a valid offset
     */
    private static int normalizeOffset(Integer offset) {
        return offset == null || offset < 0 ? 0 : offset;
    }
}
