package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OffsetLimitRequest;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Serves GET /audit from the parameter history of the caller's organization
 * (FX-03). Each row is a PARAMETER_CHANGED. Instants are read as UTC, the zone
 * the history is written in.
 */
@Service
@RequiredArgsConstructor
public class AdministrativeAuditQueryServiceImpl implements AdministrativeAuditQueryService {

    /** Page size when the query does not set one. */
    static final int DEFAULT_LIMIT = 50;

    /** Newest change first; version and id keep the order stable. */
    private static final Sort NEWEST_FIRST = Sort.by(
            Sort.Order.desc("updatedAt"), Sort.Order.desc("version"), Sort.Order.desc("id"));

    /** Newest change first version and id keep the order stable. */
    private static final Comparator<Candidate> NEWEST_CANDIDATE_FIRST = Comparator
            .comparing((Candidate candidate) -> candidate.row().getUpdatedAt(),
                    Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(candidate -> candidate.row().getVersion())
            .thenComparing(candidate -> candidate.row().getId(), Comparator.nullsFirst(Comparator.naturalOrder()))
            .reversed();

    /** History of the overrides of each organization. */
    private final OrganizationParameterHistoryRepository organizationHistoryRepository;

    /** Current parameters, read for their names. */
    private final GlobalParameterRepository parameterRepository;

    /** Tenant-owned definition metadata for audit rows without a global catalog entry. */
    private final OrganizationParameterDefinitionRepository organizationDefinitionRepository;

    /** Maps each history row to its audit entry. */
    private final AuditEntryMapper auditEntryMapper;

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
        AuditHistoryFilter filter = AuditHistoryFilter.of(effectiveQuery.getResource(),
                effectiveQuery.getActorId(), effectiveQuery.getEventType(),
                effectiveQuery.getFrom(), effectiveQuery.getTo());
        if (!filter.canMatch()) {
            // The history holds only changes and creations.
            return AuditPageDto.builder().items(List.of()).total(0L).nextOffset(null).build();
        }
        int limit = normalizeLimit(effectiveQuery.getLimit());
        int offset = normalizeOffset(effectiveQuery.getOffset());
        UUID organizationId = OrganizationContext.requireOrganizationId();
        // Both sources are read up to the end of the requested window and
        // merged, newest first.
        Pageable window = new OffsetLimitRequest(0, offset + limit, NEWEST_FIRST);
        List<Candidate> candidates = new ArrayList<>();
        long total = 0;
        if (filter.asksForChanges()) {
            Page<OrganizationParameterHistory> organizational = organizationHistoryRepository.findAll(
                    AuditHistorySpecifications.ofOrganization(filter, organizationId), window);
            total += organizational.getTotalElements();
            organizational.getContent().forEach(row -> candidates.add(new Candidate(asHistory(row), true)));
        }
        candidates.sort(NEWEST_CANDIDATE_FIRST);
        List<Candidate> slice = candidates.stream().skip(offset).limit(limit).toList();
        Map<UUID, AuditEntryDto> organizationalEntries = toOrganizationEntries(organizationId, slice);
        List<AuditEntryDto> items = slice.stream()
                .map(candidate -> organizationalEntries.get(candidate.row().getId()))
                .toList();
        long nextOffset = (long) offset + items.size();
        return AuditPageDto.builder()
                .items(items)
                .total(total)
                .nextOffset(nextOffset < total ? (int) nextOffset : null)
                .build();
    }

    /**
     * Maps the organizational rows of the slice with the previous version of
     * the same organization.
     *
     * @param organizationId organization whose history is read
     * @param slice rows of the page
     * @return the entry of each organizational row, by row id
     */
    private Map<UUID, AuditEntryDto> toOrganizationEntries(UUID organizationId, List<Candidate> slice) {
        List<UUID> rowIds = slice.stream().filter(Candidate::organizational)
                .map(candidate -> candidate.row().getId()).toList();
        if (rowIds.isEmpty()) {
            return Map.of();
        }
        Map<String, List<OrganizationParameterHistory>> priorByKey = organizationHistoryRepository
                .findPreviousVersionsOf(organizationId, rowIds).stream()
                .collect(Collectors.groupingBy(OrganizationParameterHistory::getParamKey));
        Set<String> keys = slice.stream().filter(Candidate::organizational)
                .map(candidate -> candidate.row().getParamKey()).collect(Collectors.toSet());
        Map<String, String> names = new HashMap<>();
        for (GlobalParameter parameter : parameterRepository.findByParamKeyIn(keys)) {
            names.put(parameter.getParamKey(), parameter.getName());
        }
        for (OrganizationParameterDefinition definition : organizationDefinitionRepository
                .findAllByOrganizationIdAndParamKeyIn(organizationId, List.copyOf(keys))) {
            names.put(definition.getParamKey(), definition.getName());
        }
        Map<UUID, AuditEntryDto> entries = new HashMap<>();
        for (Candidate candidate : slice) {
            if (!candidate.organizational()) {
                continue;
            }
            GlobalParameterHistory row = candidate.row();
            GlobalParameterHistory previous = priorByKey.getOrDefault(row.getParamKey(), List.of()).stream()
                    .filter(prior -> prior.getVersion() < row.getVersion())
                    .max(Comparator.comparing(OrganizationParameterHistory::getVersion))
                    .map(AdministrativeAuditQueryServiceImpl::asHistory)
                    .orElse(null);
            entries.put(row.getId(), auditEntryMapper.toEntry(row, previous, names.get(row.getParamKey())));
        }
        return entries;
    }

    /**
     * Gives an organizational row the shape of a shared history row, so one
     * mapper serves both.
     *
     * @param row organizational history row
     * @return the same version as a shared history row
     */
    private static GlobalParameterHistory asHistory(OrganizationParameterHistory row) {
        return GlobalParameterHistory.builder()
                .id(row.getId())
                .paramKey(row.getParamKey())
                .value(row.getValue())
                .version(row.getVersion())
                .reason(row.getReason())
                .updatedBy(row.getUpdatedBy())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    /**
     * A history row of the organization history.
     *
     * @param row the history row
     * @param organizational always true: only the organization history is read
     */
    private record Candidate(GlobalParameterHistory row, boolean organizational) {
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
