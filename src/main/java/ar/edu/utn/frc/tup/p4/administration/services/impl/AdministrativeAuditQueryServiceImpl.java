package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OffsetLimitRequest;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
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

    /** Newest change first across both sources; version and id keep the order stable. */
    private static final Comparator<Candidate> NEWEST_CANDIDATE_FIRST = Comparator
            .comparing((Candidate candidate) -> candidate.row().getUpdatedAt(),
                    Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(candidate -> candidate.row().getVersion())
            .thenComparing(candidate -> candidate.row().getId(), Comparator.nullsFirst(Comparator.naturalOrder()))
            .reversed();

    /** History of every version of the global parameters (the legacy history of TUP). */
    private final GlobalParameterHistoryRepository historyRepository;

    /** History of the overrides of each organization. */
    private final OrganizationParameterHistoryRepository organizationHistoryRepository;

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
        if (OrganizationContext.TUP_ORGANIZATION_ID.equals(organizationId)) {
            // The shared history predates the organizations: only TUP, the one
            // that existed, shows it.
            Page<GlobalParameterHistory> legacy = historyRepository.findAll(
                    AuditHistorySpecifications.of(filter), window);
            total += legacy.getTotalElements();
            legacy.getContent().forEach(row -> candidates.add(new Candidate(row, false)));
        }
        candidates.sort(NEWEST_CANDIDATE_FIRST);
        List<Candidate> slice = candidates.stream().skip(offset).limit(limit).toList();
        Map<UUID, AuditEntryDto> organizationalEntries = toOrganizationEntries(organizationId, slice);
        Map<UUID, AuditEntryDto> legacyEntries = toLegacyEntries(slice, filter);
        List<AuditEntryDto> items = slice.stream()
                .map(candidate -> (candidate.organizational() ? organizationalEntries : legacyEntries)
                        .get(candidate.row().getId()))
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
     * Maps the rows of the shared history in the slice.
     *
     * @param slice rows of the page
     * @param filter filters of the query
     * @return the entry of each shared row, by row id
     */
    private Map<UUID, AuditEntryDto> toLegacyEntries(List<Candidate> slice, AuditHistoryFilter filter) {
        List<GlobalParameterHistory> rows = slice.stream().filter(candidate -> !candidate.organizational())
                .map(Candidate::row).toList();
        List<AuditEntryDto> entries = toEntries(rows, filter.asksForChanges(), filter.asksForCreations());
        Map<UUID, AuditEntryDto> byId = new HashMap<>();
        for (int index = 0; index < rows.size(); index++) {
            byId.put(rows.get(index).getId(), entries.get(index));
        }
        return byId;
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
     * A history row of either source, tagged so its previous version is read
     * from the same scope.
     *
     * @param row the history row
     * @param organizational true when the row comes from the organization
     *     history
     */
    private record Candidate(GlobalParameterHistory row, boolean organizational) {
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
