package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OffsetLimitRequest;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Selects bounded audit windows across organization-owned sources. */
@Component
@RequiredArgsConstructor
class AuditHistoryPager {

    /** Wire field for actor-name order. */
    private static final String ACTOR_NAME = "actor_name";
    /** Wire field for source action order. */
    private static final String EVENT_TYPE = "event_type";
    /** Maximum filtered row count eligible for a batched actor-name sort. */
    static final int MAX_NAME_SORT_ROWS = 2000;
    /** Organization history source. */
    private final OrganizationParameterHistoryRepository organizationHistoryRepository;
    /** Display metadata from the shared catalogue. */
    private final GlobalParameterRepository parameterRepository;
    /** Organization creation source and display metadata. */
    private final OrganizationParameterDefinitionRepository organizationDefinitionRepository;
    /** Batched actor display names. */
    private final AuditActorNameLookup actorNameLookup;

    // Chooses database paging or the capped actor-name path.
    Selection select(AuditHistoryFilter filter, UUID organizationId, String text, String sort,
                             int offset, int limit) {
        String field = AuditSortResolver.field(sort);
        if (!ACTOR_NAME.equals(field) && filter.asksForChanges() != filter.asksForCreations()) {
            Page<Candidate> page = sourcePage(filter.asksForChanges(), filter, organizationId, text, sort, offset, limit);
            return new Selection(page.getContent(), page.getTotalElements(), true);
        }
        long changes = filter.asksForChanges() ? organizationHistoryRepository.count(
                AuditHistorySpecifications.ofOrganization(filter, organizationId, text)) : 0;
        long creations = filter.asksForCreations() ? organizationDefinitionRepository.count(
                AuditHistorySpecifications.ofDefinitions(filter, organizationId, text)) : 0;
        long total = changes + creations;
        if (eligibleForNameSort(field, total)) {
            Optional<Selection> named = actorSelection(filter, organizationId, text, sort, offset, limit, total);
            if (named.isPresent()) {
                return named.get();
            }

        }
        boolean applied = !ACTOR_NAME.equals(field);
        String effectiveSort = applied ? sort : null;
        if (offset >= total) {
            return new Selection(List.of(), total, applied);
        }
        if (EVENT_TYPE.equals(field) || "entity_type".equals(field)) {
            return concatenate(filter, organizationId, text, sort,
                    new OffsetLimitRequest(offset, limit, AuditSortResolver.NEWEST_FIRST), changes, creations);

        }
        // A prefix from each ordered source is sufficient for the requested
        // merged prefix.
        int prefix = (int) Math.min(Integer.MAX_VALUE, (long) offset + limit);
        List<Candidate> left = changes == 0 ? List.of()
                : sourcePage(true, filter, organizationId, text, effectiveSort, 0, prefix).getContent();
        List<Candidate> right = creations == 0 ? List.of()
                : sourcePage(false, filter, organizationId, text, effectiveSort, 0, prefix).getContent();
        Map<String, String> names = Map.of();
        if (AuditSortResolver.ordersByEntityName(effectiveSort)) {
            List<Candidate> named = new ArrayList<>(left);
            named.addAll(right);
            names = parameterNames(organizationId, named);
        }
        return new Selection(Selection.merge(left, right, Candidate.order(effectiveSort, names, Map.of()), offset, limit), total, applied);
    }

    // Keep the only whole-result path behind its explicit row-count budget.
    private static boolean eligibleForNameSort(String field, long total) {
        return ACTOR_NAME.equals(field) && total <= MAX_NAME_SORT_ROWS;
    }

    // Resolve names only after cardinality has passed the cap.
    private Optional<Selection> actorSelection(AuditHistoryFilter filter, UUID organizationId, String text,
                                               String sort, int offset, int limit, long total) {
        List<Candidate> rows = candidates(filter, organizationId, text);
        Map<String, String> actors = rows.isEmpty() ? Map.of() : actorNameLookup.namesOf(rows.stream()
                .map(candidate -> candidate.getRow().getUpdatedBy()).toList(), organizationId);
        if (rows.isEmpty() || rows.stream().anyMatch(row -> Candidate.actorName(row, actors) != null)) {
            rows.sort(Candidate.order(sort, Map.of(), actors));
            return Optional.of(new Selection(rows.stream().skip(offset).limit(limit).toList(), total, true));
        }
        return Optional.empty();
    }

    // Page source-constant orders by translating the offset across the source
    // boundary.
    private Selection concatenate(AuditHistoryFilter filter, UUID organizationId, String text, String sort,
                                  OffsetLimitRequest window, long changes, long creations) {
        long offset = window.getOffset();
        int limit = window.getPageSize();
        String field = AuditSortResolver.field(sort);
        long total = changes + creations;
        String changeValue = EVENT_TYPE.equals(field)
                ? AuditActions.PARAMETER_CHANGED : AuditEntityTypes.GLOBAL_PARAMETER;
        String creationValue = EVENT_TYPE.equals(field)
                ? AuditActions.PARAMETER_DEFINITION_CREATED : AuditEntityTypes.PARAMETER_DEFINITION;
        boolean changesFirst = (changeValue.compareTo(creationValue) < 0) != AuditSortResolver.isDescending(sort);
        long firstCount = changesFirst ? changes : creations;
        List<Candidate> rows = new ArrayList<>();
        if (offset < firstCount) {
            rows.addAll(sourcePage(changesFirst, filter, organizationId, text, null, offset,
                    (int) Math.min(limit, firstCount - offset)).getContent());
        }
        if (rows.size() < limit && total > Math.max(offset, firstCount)) {
            rows.addAll(sourcePage(!changesFirst, filter, organizationId, text, null,
                    Math.max(0, offset - firstCount), limit - rows.size()).getContent());
        }
        return new Selection(rows, total, true);
    }

    // Orders and pages one source using equivalent persisted attributes.
    private Page<Candidate> sourcePage(boolean changes, AuditHistoryFilter filter, UUID organizationId,
                                       String text, String sort, long offset, int limit) {
        if (changes) {
            Specification<OrganizationParameterHistory> specification =
                    AuditHistorySpecifications.ofOrganization(filter, organizationId, text);
            if (AuditSortResolver.ordersByEntityName(sort)) {
                specification = specification.and(AuditHistorySpecifications.orderedByEntityName(
                        organizationId, AuditSortResolver.isDescending(sort)));
            }
            return organizationHistoryRepository.findAll(specification,
                    new OffsetLimitRequest(offset, limit, AuditSortResolver.resolve(sort)))
                    .map(row -> new Candidate(asHistory(row), null));
        }
        Specification<OrganizationParameterDefinition> specification =
                AuditHistorySpecifications.ofDefinitions(filter, organizationId, text);
        if (AuditSortResolver.ordersByEntityName(sort)) {
            specification = specification.and(AuditHistorySpecifications.orderedDefinitionsByName(
                    AuditSortResolver.isDescending(sort)));
        }
        return organizationDefinitionRepository.findAll(specification,
                new OffsetLimitRequest(offset, limit, AuditSortResolver.resolveDefinitions(sort)))
                .map(AuditHistoryPager::creation);
    }

    // Adapts creation metadata to the same sortable fields as changes.
    private static Candidate creation(OrganizationParameterDefinition definition) {
        GlobalParameterHistory row = GlobalParameterHistory.builder().id(definition.getId())
                .paramKey(definition.getParamKey()).version(AuditHistorySpecifications.INITIAL_VERSION)
                .updatedAt(definition.getCreatedAt()).updatedBy(definition.getCreatedBy()).build();
        return new Candidate(row, definition);
    }

    /** Final page, cardinality and sort status. */
    @Getter
    @RequiredArgsConstructor
    static final class Selection {
        /** Only the requested page. */
        private final List<Candidate> rows;
        /** Filtered cardinality across requested sources. */
        private final long total;
        /** Whether the requested sort was applied. */
        private final boolean sortApplied;
        // Merge ordered prefixes without materializing a third complete prefix.
        private static List<Candidate> merge(List<Candidate> left, List<Candidate> right,
                                             Comparator<Candidate> comparator, int offset, int limit) {
            List<Candidate> page = new ArrayList<>();
            int leftIndex = 0;
            int rightIndex = 0;
            long merged = 0;
            while (page.size() < limit && (leftIndex < left.size() || rightIndex < right.size())) {
                Candidate next;
                if (rightIndex >= right.size() || leftIndex < left.size()
                        && comparator.compare(left.get(leftIndex), right.get(rightIndex)) <= 0) {
                    next = left.get(leftIndex++);
                } else {
                    next = right.get(rightIndex++);
                }
                if (merged >= offset) {
                    page.add(next);
                }
                merged++;
            }
            return page;
        }

    }

    // Reads only the filtered sources the event-type filter requests.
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
                candidates.add(creation(definition));
            }
        }
        return candidates;
    }

    // Current organization definition names take precedence over catalogue
    // names.
    Map<String, String> parameterNames(UUID organizationId, List<Candidate> candidates) {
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

    // Adapts organization history to the shared mapper's input, without
    // reading global history.
    static GlobalParameterHistory asHistory(OrganizationParameterHistory row) {
        return GlobalParameterHistory.builder().id(row.getId()).paramKey(row.getParamKey()).value(row.getValue())
                .version(row.getVersion()).reason(row.getReason()).updatedBy(row.getUpdatedBy())
                .updatedAt(row.getUpdatedAt()).build();
    }

    /** One filtered source row; a definition is present only for a creation. */
    @Getter
    @RequiredArgsConstructor
    static final class Candidate {
        /** Shared sortable fields. */
        private final GlobalParameterHistory row;
        /** Organization-owned creation metadata, or null for a change. */
        private final OrganizationParameterDefinition definition;

        // Orders both sources together, preserving the history's time/version/id
        // tie-breaks.
        private static Comparator<Candidate> order(String sort, Map<String, String> names, Map<String, String> actorNames) {
            String field = AuditSortResolver.field(sort);
            Comparator<String> actorOrder = AuditSortResolver.isDescending(sort)
                    ? Comparator.reverseOrder() : Comparator.naturalOrder();
            Comparator<Candidate> primary = switch (field) {
                case "entity_key" -> Comparator.comparing(candidate -> candidate.getRow().getParamKey());
                case "entity_name" -> Comparator.comparing(candidate -> Objects.requireNonNullElse(
                        names.get(candidate.getRow().getParamKey()),
                        candidate.getRow().getParamKey()).toLowerCase(Locale.ROOT));
                case ACTOR_NAME -> Comparator.comparing(candidate -> actorName(candidate, actorNames),
                        Comparator.nullsLast(actorOrder));
                case EVENT_TYPE -> Comparator.comparing(candidate -> candidate.getDefinition() == null
                        ? AuditActions.PARAMETER_CHANGED : AuditActions.PARAMETER_DEFINITION_CREATED);
                case "entity_type" -> Comparator.comparing(candidate -> candidate.getDefinition() == null
                        ? AuditEntityTypes.GLOBAL_PARAMETER : AuditEntityTypes.PARAMETER_DEFINITION);
                default -> Comparator.comparing(candidate -> candidate.getRow().getUpdatedAt());
            };
            boolean time = !Set.of("entity_key", "entity_name", ACTOR_NAME, EVENT_TYPE, "entity_type").contains(field);
            if (!ACTOR_NAME.equals(field)
                    && (AuditSortResolver.isDescending(sort) || time && !"occurred_at".equals(field))) {
                primary = primary.reversed();
            }
            if (!time) {
                primary = primary.thenComparing(candidate -> candidate.getRow().getUpdatedAt(), Comparator.reverseOrder());
            }
            // UUID text comparison matches the database's unsigned UUID order,
            // unlike UUID.compareTo.
            return primary.thenComparing(candidate -> candidate.getRow().getVersion(), Comparator.reverseOrder())
                    .thenComparing(candidate -> candidate.getRow().getId().toString(), Comparator.reverseOrder())
                    .thenComparing(candidate -> candidate.getDefinition() == null ? 0 : 1);
        }

        // Unknown actors stay last in either direction; equal names retain the
        // time/id order.
        private static String actorName(Candidate candidate, Map<String, String> actorNames) {
            String actorId = candidate.getRow().getUpdatedBy();
            String name = StringUtils.hasText(actorId) ? actorNames.get(actorId) : null;
            return StringUtils.hasText(name) ? name.trim().toLowerCase(Locale.ROOT) : null;
        }

    }

}
