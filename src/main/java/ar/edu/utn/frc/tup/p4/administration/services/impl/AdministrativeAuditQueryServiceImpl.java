package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditHistoryPager.Candidate;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditHistoryPager.Selection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Coordinates audit window selection and response mapping. */
@Service
@RequiredArgsConstructor
public class AdministrativeAuditQueryServiceImpl implements AdministrativeAuditQueryService {

    /** Page size when the query does not set one. */
    static final int DEFAULT_LIMIT = 50;
    /** Bounded paging and sorting strategies. */
    private final AuditHistoryPager pager;
    /** Predecessors for changes on the selected page. */
    private final OrganizationParameterHistoryRepository organizationHistoryRepository;
    /** Maps both kinds of audit rows. */
    private final AuditEntryMapper auditEntryMapper;

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public AuditPageDto findAuditEvents(AuditQueryDto query) {
        AuditQueryDto effective = query == null ? AuditQueryDto.builder().build() : query;
        AuditHistoryFilter filter = AuditHistoryFilter.of(effective.getResource(), effective.getActorId(),
                effective.getEventType(), effective.getFrom(), effective.getTo());
        if (!filter.canMatch()) {
            return AuditPageDto.builder().items(List.of()).total(0L).build();
        }
        UUID organizationId = OrganizationContext.requireOrganizationId();
        int offset = effective.getOffset() == null ? 0 : Math.max(0, effective.getOffset());
        int limit = normalizeLimit(effective.getLimit());
        Selection selection = pager.select(filter, organizationId, effective.getQ(), effective.getSort(), offset, limit);
        List<Candidate> slice = selection.getRows();
        Map<String, String> names = pager.parameterNames(organizationId, slice);
        Map<UUID, AuditEntryDto> changes = toOrganizationEntries(organizationId, slice, names);
        List<AuditEntryDto> items = slice.stream().map(candidate -> candidate.getDefinition() == null
                ? changes.get(candidate.getRow().getId())
                : auditEntryMapper.toOrganizationDefinitionCreatedEntry(candidate.getDefinition())).toList();
        long nextOffset = (long) offset + items.size();
        return AuditPageDto.builder().items(items).total(selection.getTotal())
                .nextOffset(nextOffset < selection.getTotal() ? (int) nextOffset : null)
                .sortApplied(selection.isSortApplied()).build();
    }

    // Fetches previous values only for history rows of the final page.
    private Map<UUID, AuditEntryDto> toOrganizationEntries(UUID organizationId, List<Candidate> slice,
                                                         Map<String, String> names) {
        List<UUID> rowIds = slice.stream().filter(candidate -> candidate.getDefinition() == null)
                .map(candidate -> candidate.getRow().getId()).toList();
        if (rowIds.isEmpty()) {
            return Map.of();
        }
        Map<String, List<OrganizationParameterHistory>> priorByKey = organizationHistoryRepository
                .findPreviousVersionsOf(organizationId, rowIds).stream()
                .collect(Collectors.groupingBy(OrganizationParameterHistory::getParamKey));
        Map<UUID, AuditEntryDto> entries = new HashMap<>();
        for (Candidate candidate : slice) {
            if (candidate.getDefinition() != null) {
                continue;
            }
            GlobalParameterHistory row = candidate.getRow();
            GlobalParameterHistory previous = priorByKey.getOrDefault(row.getParamKey(), List.of()).stream()
                    .filter(prior -> prior.getVersion() < row.getVersion())
                    .max(Comparator.comparing(OrganizationParameterHistory::getVersion))
                    .map(AuditHistoryPager::asHistory).orElse(null);
            entries.put(row.getId(), auditEntryMapper.toEntry(row, previous, names.get(row.getParamKey())));
        }
        return entries;
    }
    // Keeps the page size within the query contract.
    private static int normalizeLimit(Integer limit) {
        return limit == null || limit < AuditQueryDto.MIN_LIMIT
                ? DEFAULT_LIMIT : Math.min(limit, AuditQueryDto.MAX_LIMIT);
    }
}
