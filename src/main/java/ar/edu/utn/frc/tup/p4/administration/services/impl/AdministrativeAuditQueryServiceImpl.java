package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Serves organization parameter changes and organization-owned definition creations.
 * Both filtered sources are merged before sorting and offset/limit pagination.
 * Global parameters supply display metadata only, never global audit rows.
 */
@Service
@RequiredArgsConstructor
public class AdministrativeAuditQueryServiceImpl implements AdministrativeAuditQueryService {

    /** Page size when the query does not set one. */
    static final int DEFAULT_LIMIT = 50;

    /** Maximum filtered row count eligible for a batched actor-name sort. */
    static final int MAX_NAME_SORT_ROWS = 2000;

    /** History of the overrides of each organization. */
    private final OrganizationParameterHistoryRepository organizationHistoryRepository;

    /** Current global parameters, read only for their names. */
    private final GlobalParameterRepository parameterRepository;

    /** Organization-owned definitions, also a source of creation events. */
    private final OrganizationParameterDefinitionRepository organizationDefinitionRepository;

    /** Maps both kinds of audit rows. */
    private final AuditEntryMapper auditEntryMapper;

    /** Mockable bridge to the existing batched users directory lookup. */
    private final AuditActorNameLookup actorNameLookup;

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
        List<Candidate> candidates = candidates(filter, organizationId, effective.getQ());
        Map<String, String> names = parameterNames(organizationId, candidates);
        boolean actorSort = "actor_name".equals(AuditSortResolver.field(effective.getSort()));
        boolean sortApplied = !actorSort || candidates.size() <= MAX_NAME_SORT_ROWS;
        Map<String, String> actorNames = Map.of();
        if (actorSort && sortApplied && !candidates.isEmpty()) {
            actorNames = actorNameLookup.namesOf(candidates.stream()
                    .map(candidate -> candidate.getRow().getUpdatedBy()).toList(), organizationId);
            Map<String, String> resolvedNames = actorNames;
            sortApplied = candidates.stream().anyMatch(candidate -> actorName(candidate, resolvedNames) != null);
        }
        candidates.sort(order(sortApplied ? effective.getSort() : null, names, actorNames));
        int offset = effective.getOffset() == null ? 0 : Math.max(0, effective.getOffset());
        int limit = normalizeLimit(effective.getLimit());
        List<Candidate> slice = candidates.stream().skip(offset).limit(limit).toList();
        Map<UUID, AuditEntryDto> changes = toOrganizationEntries(organizationId, slice, names);
        List<AuditEntryDto> items = slice.stream().map(candidate -> candidate.getDefinition() == null
                ? changes.get(candidate.getRow().getId())
                : auditEntryMapper.toOrganizationDefinitionCreatedEntry(candidate.getDefinition())).toList();
        long nextOffset = (long) offset + items.size();
        return AuditPageDto.builder().items(items).total((long) candidates.size())
                .nextOffset(nextOffset < candidates.size() ? (int) nextOffset : null)
                .sortApplied(sortApplied).build();
    }

    /** Reads only the filtered sources the event-type filter requests. */
    private List<Candidate> candidates(AuditHistoryFilter filter, UUID organizationId, String text) {
        List<Candidate> candidates = new ArrayList<>();
        if (filter.asksForChanges()) {
            for (OrganizationParameterHistory row : organizationHistoryRepository.findAll(
                    AuditHistorySpecifications.ofOrganization(filter, organizationId, text))) {
                candidates.add(new Candidate(asHistory(row), null));
            }
        }
        if (filter.asksForCreations()) {
            for (OrganizationParameterDefinition definition : organizationDefinitionRepository.findAll(
                    AuditHistorySpecifications.ofDefinitions(filter, organizationId, text))) {
                GlobalParameterHistory row = GlobalParameterHistory.builder().id(definition.getId())
                        .paramKey(definition.getParamKey()).version(AuditHistorySpecifications.INITIAL_VERSION)
                        .updatedAt(definition.getCreatedAt()).updatedBy(definition.getCreatedBy()).build();
                candidates.add(new Candidate(row, definition));
            }
        }
        return candidates;
    }

    /** Current organization definition names take precedence over catalogue names. */
    private Map<String, String> parameterNames(UUID organizationId, List<Candidate> candidates) {
        Set<String> keys = candidates.stream().map(candidate -> candidate.getRow().getParamKey())
                .collect(Collectors.toSet());
        if (keys.isEmpty()) {
            return Map.of();
        }
        Map<String, String> names = new HashMap<>();
        for (GlobalParameter parameter : parameterRepository.findByParamKeyIn(keys)) {
            names.put(parameter.getParamKey(), parameter.getName());
        }
        for (OrganizationParameterDefinition definition : organizationDefinitionRepository
                .findAllByOrganizationIdAndParamKeyIn(organizationId, List.copyOf(keys))) {
            names.put(definition.getParamKey(), definition.getName());
        }
        for (Candidate candidate : candidates) {
            if (candidate.getDefinition() != null) {
                names.put(candidate.getRow().getParamKey(), candidate.getDefinition().getName());
            }
        }
        return names;
    }

    /** Orders both sources together, preserving the history's time/version/id tie-breaks. */
    private static Comparator<Candidate> order(String sort, Map<String, String> names, Map<String, String> actorNames) {
        String field = AuditSortResolver.field(sort);
        Comparator<String> actorOrder = AuditSortResolver.isDescending(sort)
                ? Comparator.reverseOrder() : Comparator.naturalOrder();
        Comparator<Candidate> primary = switch (field) {
            case "entity_key" -> Comparator.comparing(candidate -> candidate.getRow().getParamKey());
            case "entity_name" -> Comparator.comparing(candidate -> entityName(candidate, names));
            case "actor_name" -> Comparator.comparing(candidate -> actorName(candidate, actorNames),
                    Comparator.nullsLast(actorOrder));
            case "event_type" -> Comparator.comparing(candidate -> candidate.getDefinition() == null
                    ? AuditActions.PARAMETER_CHANGED : AuditActions.PARAMETER_DEFINITION_CREATED);
            case "entity_type" -> Comparator.comparing(candidate -> candidate.getDefinition() == null
                    ? AuditEntityTypes.GLOBAL_PARAMETER : AuditEntityTypes.PARAMETER_DEFINITION);
            default -> Comparator.comparing(candidate -> candidate.getRow().getUpdatedAt());
        };
        boolean time = !Set.of("entity_key", "entity_name", "actor_name", "event_type", "entity_type").contains(field);
        if (!"actor_name".equals(field)
                && (AuditSortResolver.isDescending(sort) || time && !"occurred_at".equals(field))) {
            primary = primary.reversed();
        }
        if (!time) {
            primary = primary.thenComparing(candidate -> candidate.getRow().getUpdatedAt(), Comparator.reverseOrder());
        }
        // UUID text comparison matches the database's unsigned UUID order, unlike UUID.compareTo.
        return primary.thenComparing(candidate -> candidate.getRow().getVersion(), Comparator.reverseOrder())
                .thenComparing(candidate -> candidate.getRow().getId().toString(), Comparator.reverseOrder())
                .thenComparing(candidate -> candidate.getDefinition() == null ? 0 : 1);
    }

    /** Unknown actors stay last in either direction; equal names retain the time/id order. */
    private static String actorName(Candidate candidate, Map<String, String> actorNames) {
        String actorId = candidate.getRow().getUpdatedBy();
        String name = StringUtils.hasText(actorId) ? actorNames.get(actorId) : null;
        return StringUtils.hasText(name) ? name.trim().toLowerCase(Locale.ROOT) : null;
    }

    /** Uses the same null coalescing and case folding as the original SQL name order. */
    private static String entityName(Candidate candidate, Map<String, String> names) {
        String key = candidate.getRow().getParamKey();
        String name = names.get(key);
        return (name == null ? key : name).toLowerCase(Locale.ROOT);
    }

    /** Fetches previous values only for history rows of the final page. */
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
                    .map(AdministrativeAuditQueryServiceImpl::asHistory).orElse(null);
            entries.put(row.getId(), auditEntryMapper.toEntry(row, previous, names.get(row.getParamKey())));
        }
        return entries;
    }

    /** Adapts organization history to the shared mapper's input, without reading global history. */
    private static GlobalParameterHistory asHistory(OrganizationParameterHistory row) {
        return GlobalParameterHistory.builder().id(row.getId()).paramKey(row.getParamKey()).value(row.getValue())
                .version(row.getVersion()).reason(row.getReason()).updatedBy(row.getUpdatedBy())
                .updatedAt(row.getUpdatedAt()).build();
    }

    /** One filtered source row; a definition is present only for a creation. */
    @Getter
    @RequiredArgsConstructor
    private static final class Candidate {
        /** Shared sortable fields. */
        private final GlobalParameterHistory row;
        /** Organization-owned creation metadata, or null for a change. */
        private final OrganizationParameterDefinition definition;
    }

    /** Keeps the page size within the query contract. */
    private static int normalizeLimit(Integer limit) {
        return limit == null || limit < AuditQueryDto.MIN_LIMIT
                ? DEFAULT_LIMIT : Math.min(limit, AuditQueryDto.MAX_LIMIT);
    }
}
