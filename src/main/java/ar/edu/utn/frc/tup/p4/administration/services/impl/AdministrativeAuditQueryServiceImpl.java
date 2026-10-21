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
import java.util.HashMap;
import java.util.LinkedHashSet;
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

    /**
     * Author of the rows a migration seeded: a seed is no one's action. Every
     * migration that seeds a definition must keep writing created_by =
     * 'SYSTEM_SEED' (docs/Contracts/CONTRATOS.md Â§4), or its version 1 would
     * show as a creation.
     */
    static final String SEED_AUTHOR = "SYSTEM_SEED";

    /** Version a parameter gets when it is created. */
    private static final int INITIAL_VERSION = 1;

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
        if (OrganizationContext.currentOrganizationId().isPresent()) {
            // This history holds platform parameters only.
            return AuditPageDto.builder().items(List.of()).total(0L).nextOffset(null).build();
        }
        AuditQueryDto effectiveQuery = query == null ? AuditQueryDto.builder().build() : query;
        Set<String> eventTypes = requestedEventTypes(effectiveQuery.getEventType());
        boolean changes = eventTypes.isEmpty() || eventTypes.contains(AuditActions.PARAMETER_CHANGED);
        boolean creations = eventTypes.isEmpty()
                || eventTypes.contains(AuditActions.PARAMETER_DEFINITION_CREATED);
        if (!changes && !creations) {
            // The history holds only changes and creations.
            return AuditPageDto.builder().items(List.of()).total(0L).nextOffset(null).build();
        }
        int limit = normalizeLimit(effectiveQuery.getLimit());
        int offset = normalizeOffset(effectiveQuery.getOffset());
        Page<GlobalParameterHistory> page = historyRepository.findAll(
                filtersOf(effectiveQuery, changes, creations), new OffsetLimitRequest(offset, limit, NEWEST_FIRST));
        List<AuditEntryDto> items = toEntries(page.getContent(), changes, creations);
        long nextOffset = (long) offset + items.size();
        return AuditPageDto.builder()
                .items(items)
                .total(page.getTotalElements())
                .nextOffset(nextOffset < page.getTotalElements() ? (int) nextOffset : null)
                .build();
    }

    /**
     * Cleans the event types of the query: trimmed, without blanks or repeats.
     *
     * @param eventTypes event types as they came, possibly null
     * @return the types to match; empty means no event type filter
     */
    private static Set<String> requestedEventTypes(List<String> eventTypes) {
        if (eventTypes == null) {
            return Set.of();
        }
        return eventTypes.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));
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
     * Rows that are the creation of a definition, as {@link #isCreation} tells it,
     * so the event type filter can keep them or leave them out.
     *
     * @return version 1 of the definitions no migration seeded
     */
    private static Specification<GlobalParameterHistory> definitionCreations() {
        return (root, criteria, builder) -> {
            Subquery<String> createdKeys = criteria.subquery(String.class);
            Root<ParameterDefinition> definition = createdKeys.from(ParameterDefinition.class);
            createdKeys.select(definition.get("paramKey"))
                    .where(builder.notEqual(definition.get("createdBy"), SEED_AUTHOR));
            return builder.and(
                    builder.equal(root.get("version"), INITIAL_VERSION),
                    root.get("paramKey").in(createdKeys));
        };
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
     * Builds the AND of the filters the query sets.
     *
     * @param query filters of the query
     * @param changes whether parameter changes are asked for
     * @param creations whether definition creations are asked for
     * @return the combined specification, unrestricted without filters
     */
    private Specification<GlobalParameterHistory> filtersOf(AuditQueryDto query, boolean changes,
                                                            boolean creations) {
        List<Specification<GlobalParameterHistory>> filters = new ArrayList<>();
        if (changes != creations) {
            Specification<GlobalParameterHistory> definitionCreations = definitionCreations();
            filters.add(creations ? definitionCreations : Specification.not(definitionCreations));
        }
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
