package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Turns an {@link AuditHistoryFilter} into a query over the parameter history.
 * GET /audit and the audit export use it, so both select the same rows.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditHistorySpecifications {

    /** Attribute holding the parameter key of a history row. */
    private static final String PARAM_KEY = "paramKey";

    /** Attribute holding the owning organization. */
    private static final String ORGANIZATION_ID = "organizationId";

    /** Escape character of the LIKE patterns of the free text. */
    private static final char LIKE_ESCAPE = '\\';

    /** Attribute holding the name of a parameter definition. */
    private static final String NAME = "name";

    /** Attribute holding the instant of a history row. */
    private static final String UPDATED_AT = "updatedAt";

    /**
     * Author of the rows a migration seeded: a seed is no one's action. Every
     * migration that seeds a definition must keep writing created_by =
     * 'SYSTEM_SEED' (docs/Contracts/CONTRATOS.md §4), or its version 1 would
     * show as a creation.
     */
    public static final String SEED_AUTHOR = "SYSTEM_SEED";

    /** Version a parameter gets when it is created. */
    public static final int INITIAL_VERSION = 1;

    /**
     * Builds the AND of the filters the query sets. With changes and creations
     * both asked for (or neither), the event type adds no condition.
     *
     * @param filter filters of the query
     * @return the combined specification, unrestricted without filters
     */
    public static Specification<GlobalParameterHistory> of(AuditHistoryFilter filter) {
        List<Specification<GlobalParameterHistory>> filters = new ArrayList<>();
        boolean changes = filter.asksForChanges();
        boolean creations = filter.asksForCreations();
        if (changes != creations) {
            Specification<GlobalParameterHistory> definitionCreations = definitionCreations();
            filters.add(creations ? definitionCreations : Specification.not(definitionCreations));
        }
        if (filter.resource() != null) {
            String resource = filter.resource();
            filters.add((root, criteria, builder) -> builder.equal(root.get(PARAM_KEY), resource));
        }
        if (filter.actorId() != null) {
            String actorId = filter.actorId();
            filters.add((root, criteria, builder) -> builder.equal(root.get("updatedBy"), actorId));
        }
        if (filter.from() != null) {
            LocalDateTime from = toUtc(filter.from());
            filters.add((root, criteria, builder) -> builder.greaterThanOrEqualTo(root.get(UPDATED_AT), from));
        }
        if (filter.to() != null) {
            LocalDateTime to = toUtc(filter.to());
            filters.add((root, criteria, builder) -> builder.lessThanOrEqualTo(root.get(UPDATED_AT), to));
        }
        return Specification.allOf(filters);
    }

    /**
     * History of one organization only, narrowed by resource, actor, period.
     * @param filter filters of the query
     * @param organizationId organization whose history is read
     * @return the combined specification
     */
    public static Specification<OrganizationParameterHistory> ofOrganization(AuditHistoryFilter filter,
                                                                              UUID organizationId) {
        return ofOrganization(filter, organizationId, null);
    }

    /**
     * History of one organization, narrowed by the filters and a free text.
     * @param filter filters of the query
     * @param organizationId organization whose history is read
     * @param text free text, or null or blank for no text filter
     * @return the combined specification
     */
    public static Specification<OrganizationParameterHistory> ofOrganization(AuditHistoryFilter filter,
                                                                              UUID organizationId,
                                                                              String text) {
        List<Specification<OrganizationParameterHistory>> filters = new ArrayList<>();
        if (StringUtils.hasText(text)) {
            filters.add(matchingText(text.trim(), organizationId));
        }
        filters.add((root, criteria, builder) -> builder.equal(root.get(ORGANIZATION_ID), organizationId));
        if (filter.resource() != null) {
            String resource = filter.resource();
            filters.add((root, criteria, builder) -> builder.equal(root.get(PARAM_KEY), resource));
        }
        if (filter.actorId() != null) {
            String actorId = filter.actorId();
            filters.add((root, criteria, builder) -> builder.equal(root.get("updatedBy"), actorId));
        }
        if (filter.from() != null) {
            LocalDateTime from = toUtc(filter.from());
            filters.add((root, criteria, builder) -> builder.greaterThanOrEqualTo(root.get(UPDATED_AT), from));
        }
        if (filter.to() != null) {
            LocalDateTime to = toUtc(filter.to());
            filters.add((root, criteria, builder) -> builder.lessThanOrEqualTo(root.get(UPDATED_AT), to));
        }
        return Specification.allOf(filters);
    }

    /**
     * Selects creation rows only from definitions owned by the requested organization.
     * @param filter normalized audit filters
     * @param organizationId owning organization
     * @param text optional literal, case-insensitive free text
     * @return tenant-scoped creation filters
     */
    public static Specification<OrganizationParameterDefinition> ofDefinitions(AuditHistoryFilter filter,
                                                                                UUID organizationId,
                                                                                String text) {
        return (root, criteria, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get(ORGANIZATION_ID), organizationId));
            if (filter.resource() != null) {
                predicates.add(builder.equal(root.get(PARAM_KEY), filter.resource()));
            }
            if (filter.actorId() != null) {
                predicates.add(builder.equal(root.get("createdBy"), filter.actorId()));
            }
            if (filter.from() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("createdAt"), toUtc(filter.from())));
            }
            if (filter.to() != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get("createdAt"), toUtc(filter.to())));
            }
            if (StringUtils.hasText(text)) {
                String pattern = "%" + escapeLike(text.trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get(PARAM_KEY)), pattern, LIKE_ESCAPE),
                        builder.like(builder.lower(root.get(NAME)), pattern, LIKE_ESCAPE),
                        builder.like(builder.lower(root.get("createdBy")), pattern, LIKE_ESCAPE)));
            }
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    /**
     * Orders by the name each row shows (own definition, catalogue, key),
     * ignoring case. Use it with an unsorted pageable: a sorted one replaces it.
     * @param organizationId organization whose definitions name the rows
     * @param descending true for Z to A
     * @return specification that only sets the order of the row query
     */
    public static Specification<OrganizationParameterHistory> orderedByEntityName(UUID organizationId,
                                                                                   boolean descending) {
        return (root, criteria, builder) -> {
            // The count query needs no order. Equal names keep the default order.
            Class<?> resultType = criteria.getResultType();
            if (Long.class.equals(resultType) || long.class.equals(resultType)) {
                return null;
            }
            Subquery<String> ownName = criteria.subquery(String.class);
            Root<OrganizationParameterDefinition> own = ownName.from(OrganizationParameterDefinition.class);
            ownName.select(own.<String>get(NAME)).where(
                    builder.equal(own.get(ORGANIZATION_ID), organizationId),
                    builder.equal(own.get(PARAM_KEY), root.get(PARAM_KEY)));
            Subquery<String> sharedName = criteria.subquery(String.class);
            Root<GlobalParameter> shared = sharedName.from(GlobalParameter.class);
            sharedName.select(shared.<String>get(NAME))
                    .where(builder.equal(shared.get(PARAM_KEY), root.get(PARAM_KEY)));
            // Lower case, so the order does not depend on the database
            // collation: Zeta goes after alpha.
            Expression<String> name = builder.lower(builder.coalesce(builder.coalesce(ownName, sharedName),
                    root.<String>get(PARAM_KEY)));
            criteria.orderBy(
                    descending ? builder.desc(name) : builder.asc(name),
                    builder.desc(root.get(UPDATED_AT)),
                    builder.desc(root.get("version")),
                    builder.desc(root.get("id")));
            return null;
        };
    }

    /**
     * Orders creations by the same case-folded display name as history rows.
     * @param descending true for descending name order
     * @return ordering specification, to combine with an unsorted pageable
     */
    public static Specification<OrganizationParameterDefinition> orderedDefinitionsByName(boolean descending) {
        return (root, criteria, builder) -> {
            if (!Long.class.equals(criteria.getResultType()) && !long.class.equals(criteria.getResultType())) {
                Expression<String> name = builder.lower(builder.coalesce(root.<String>get(NAME),
                        root.<String>get(PARAM_KEY)));
                criteria.orderBy(descending ? builder.desc(name) : builder.asc(name),
                        builder.desc(root.get("createdAt")), builder.desc(root.get("id")));
            }
            return null;
        };
    }

    /**
     * Rows whose key, author or parameter name contain the text, any case.
     * The name is the catalogue's or the organization's own definition.
     *
     * @param text text to find, already trimmed and not blank
     * @param organizationId organization whose own definitions name the rows
     * @return the specification of the matching rows
     */
    private static Specification<OrganizationParameterHistory> matchingText(String text, UUID organizationId) {
        String pattern = "%" + escapeLike(text.toLowerCase(Locale.ROOT)) + "%";
        return (root, criteria, builder) -> {
            Subquery<Integer> sharedName = criteria.subquery(Integer.class);
            Root<GlobalParameter> shared = sharedName.from(GlobalParameter.class);
            sharedName.select(builder.literal(1)).where(
                    builder.equal(shared.get(PARAM_KEY), root.get(PARAM_KEY)),
                    builder.like(builder.lower(shared.get(NAME)), pattern, LIKE_ESCAPE));
            Subquery<Integer> ownName = criteria.subquery(Integer.class);
            Root<OrganizationParameterDefinition> own = ownName.from(OrganizationParameterDefinition.class);
            ownName.select(builder.literal(1)).where(
                    builder.equal(own.get(ORGANIZATION_ID), organizationId),
                    builder.equal(own.get(PARAM_KEY), root.get(PARAM_KEY)),
                    builder.like(builder.lower(own.get(NAME)), pattern, LIKE_ESCAPE));
            return builder.or(
                    builder.like(builder.lower(root.get(PARAM_KEY)), pattern, LIKE_ESCAPE),
                    builder.like(builder.lower(root.get("updatedBy")), pattern, LIKE_ESCAPE),
                    builder.exists(sharedName),
                    builder.exists(ownName));
        };
    }

    /**
     * Makes the wildcards of LIKE literal, so a typed % or _ finds itself.
     *
     * @param text text typed by the person
     * @return the text with its wildcards escaped
     */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /**
     * Rows that are the creation of a definition: version 1 of a definition no
     * migration seeded, so the event type filter can keep them or leave them out.
     *
     * @return the specification of the creation rows
     */
    static Specification<GlobalParameterHistory> definitionCreations() {
        return (root, criteria, builder) -> {
            Subquery<String> createdKeys = criteria.subquery(String.class);
            Root<ParameterDefinition> definition = createdKeys.from(ParameterDefinition.class);
            createdKeys.select(definition.get(PARAM_KEY))
                    .where(builder.notEqual(definition.get("createdBy"), SEED_AUTHOR));
            return builder.and(
                    builder.equal(root.get("version"), INITIAL_VERSION),
                    root.get(PARAM_KEY).in(createdKeys));
        };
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
}
