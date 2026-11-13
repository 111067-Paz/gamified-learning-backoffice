package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Temporary export-only compatibility bridge; WU-6 replaces the source. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class ParameterAuditSpecifications {

    /** Entity key attribute. */
    private static final String PARAM_KEY = "paramKey";
    /** Tenant attribute. */
    private static final String ORGANIZATION_ID = "organizationId";
    /** History instant attribute. */
    private static final String UPDATED_AT = "updatedAt";

    /** Preserves the legacy export predicates without the removed GET pager.
     * @param filter export filters
     * @param organizationId owning organization
     * @return tenant-scoped history specification
     */
    static Specification<OrganizationParameterHistory> ofOrganization(
            AuditHistoryFilter filter, UUID organizationId) {
        List<Specification<OrganizationParameterHistory>> filters = new ArrayList<>();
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
            LocalDateTime from = LocalDateTime.ofInstant(filter.from(), ZoneOffset.UTC);
            filters.add((root, criteria, builder) -> builder.greaterThanOrEqualTo(root.get(UPDATED_AT), from));
        }
        if (filter.to() != null) {
            LocalDateTime to = LocalDateTime.ofInstant(filter.to(), ZoneOffset.UTC);
            filters.add((root, criteria, builder) -> builder.lessThanOrEqualTo(root.get(UPDATED_AT), to));
        }
        return Specification.allOf(filters);
    }
}
