package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OffsetLimitRequest;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Serves GET /audit from the global parameter history (FX-03). Each row is a
 * PARAMETER_CHANGED, seeds included, except the version 1 of a definition
 * created from the catalogue: a PARAMETER_DEFINITION_CREATED. Instants are
 * read as UTC, the zone the history is written in.
 */
@Service
@RequiredArgsConstructor
public class AdministrativeAuditQueryServiceImpl implements AdministrativeAuditQueryService {

    /** Page size when the query does not set one. */
    static final int DEFAULT_LIMIT = 50;

    /** Author of the rows a migration seeded, as the history filters read it. */
    static final String SEED_AUTHOR = AuditHistorySpecifications.SEED_AUTHOR;

    /** Version a parameter gets when it is created. */
    private static final int INITIAL_VERSION = AuditHistorySpecifications.INITIAL_VERSION;

    /** Newest change first; version and id keep the order stable. */
    private static final Sort NEWEST_FIRST = Sort.by(
            Sort.Order.desc("updatedAt"), Sort.Order.desc("version"), Sort.Order.desc("id"));

    /** History of every version of the global parameters. */
    private final GlobalParameterHistoryRepository historyRepository;

    /** Current parameters, read for their names. */
    private final GlobalParameterRepository parameterRepository;

    /** Catalogue of definitions, read to tell a creation from a change. */
    private final ParameterDefinitionRepository definitionRepository;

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
        OrganizationContext.requirePlatformContext();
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
        Page<GlobalParameterHistory> page = historyRepository.findAll(
                AuditHistorySpecifications.of(filter), new OffsetLimitRequest(offset, limit, NEWEST_FIRST));
        List<AuditEntryDto> items = toEntries(page.getContent(), filter.asksForChanges(),
                filter.asksForCreations());
        long nextOffset = (long) offset + items.size();
        return AuditPageDto.builder()
                .items(items)
                .total(page.getTotalElements())
                .nextOffset(nextOffset < page.getTotalElements() ? (int) nextOffset : null)
                .build();
    }

    /**
     * Maps a page with the previous values, names and definitions it needs.
     *
     * @param rows history rows of the page
     * @param changes whether the page may hold changes
     * @param creations whether the page may hold creations
     * @return one entry per row, in the same order
     */
    private List<AuditEntryDto> toEntries(List<GlobalParameterHistory> rows, boolean changes, boolean creations) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<String> keys = rows.stream().map(GlobalParameterHistory::getParamKey).collect(Collectors.toSet());
        Map<String, List<GlobalParameterHistory>> priorByKey = new HashMap<>();
        // Not Collectors.toMap: a parameter without name must not fail the page.
        Map<String, String> names = new HashMap<>();
        if (changes) {
            List<UUID> rowIds = rows.stream().map(GlobalParameterHistory::getId).toList();
            priorByKey.putAll(historyRepository.findPreviousVersionsOf(rowIds).stream()
                    .collect(Collectors.groupingBy(GlobalParameterHistory::getParamKey)));
            for (GlobalParameter parameter : parameterRepository.findByParamKeyIn(keys)) {
                names.put(parameter.getParamKey(), parameter.getName());
            }
        }
        Map<String, ParameterDefinition> created = new HashMap<>();
        if (creations) {
            for (ParameterDefinition definition : definitionRepository.findAllById(keys)) {
                if (!SEED_AUTHOR.equals(definition.getCreatedBy())) {
                    created.put(definition.getParamKey(), definition);
                }
            }
        }
        return rows.stream()
                .map(row -> isCreation(row, created)
                        ? auditEntryMapper.toDefinitionCreatedEntry(row, created.get(row.getParamKey()))
                        : auditEntryMapper.toEntry(
                                row,
                                previousOf(row, priorByKey.getOrDefault(row.getParamKey(), List.of())),
                                names.get(row.getParamKey())))
                .toList();
    }

    /**
     * Whether a row is the first version a definition created from the
     * catalogue wrote; a migration seed is never a creation.
     *
     * @param row history row of the page
     * @param created definitions of the page that no migration seeded
     * @return true for the version 1 of a created definition
     */
    private static boolean isCreation(GlobalParameterHistory row, Map<String, ParameterDefinition> created) {
        return INITIAL_VERSION == row.getVersion() && created.containsKey(row.getParamKey());
    }

    /**
     * Finds the version right before a row: the highest one below it. A gap
     * in the numbering still finds the last value that was in force.
     *
     * @param row history row of the page
     * @param history previous versions of the page rows of the same parameter
     * @return the previous version, or null when the row is the first one
     */
    private static GlobalParameterHistory previousOf(GlobalParameterHistory row,
                                                     List<GlobalParameterHistory> history) {
        GlobalParameterHistory previous = null;
        for (GlobalParameterHistory candidate : history) {
            boolean earlier = candidate.getVersion() < row.getVersion();
            if (earlier && (previous == null || candidate.getVersion() > previous.getVersion())) {
                previous = candidate;
            }
        }
        return previous;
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
