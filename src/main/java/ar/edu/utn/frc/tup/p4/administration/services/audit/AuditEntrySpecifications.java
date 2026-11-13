package ar.edu.utn.frc.tup.p4.administration.services.audit;

import ar.edu.utn.frc.tup.p4.administration.entities.AuditEntry;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Database-only filtering and stable ordering of organization audit entries. */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditEntrySpecifications {

    /** Instant attribute used by filters and tie-breaking. */
    private static final String OCCURRED_AT = "occurredAt";
    /** Literal LIKE escape character. */
    private static final char LIKE_ESCAPE = '\\';

    /** Builds all predicates, always including organization isolation.
     * @param filter normalized query filters
     * @param organizationId required owning organization
     * @return combined database predicate
     */
    public static Specification<AuditEntry> of(AuditHistoryFilter filter, UUID organizationId) {
        Objects.requireNonNull(organizationId, "Audit reads require an organization");
        Objects.requireNonNull(filter, "Audit filters must not be null");
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("organizationId"), organizationId));
            if (filter.resource() != null) {
                predicates.add(builder.equal(root.get("entityKey"), filter.resource()));
            }
            if (filter.actorId() != null) {
                predicates.add(builder.equal(root.get("actorId"), filter.actorId()));
            }
            if (!filter.eventTypes().isEmpty()) {
                predicates.add(root.get("eventType").in(filter.eventTypes()));
            }
            if (!filter.entityTypes().isEmpty()) {
                predicates.add(root.get("entityType").in(filter.entityTypes()));
            }
            if (filter.courseId() != null) {
                predicates.add(builder.equal(root.get("courseId"), filter.courseId()));
            }
            if (filter.from() != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get(OCCURRED_AT), filter.from()));
            }
            if (filter.to() != null) {
                predicates.add(builder.lessThanOrEqualTo(root.get(OCCURRED_AT), filter.to()));
            }
            appendTextPredicate(predicates, filter, root, builder);
            return builder.and(predicates.toArray(new Predicate[0]));
        };
    }

    /** Adds the optional literal search across historical row fields.
     * @param predicates conjunction being assembled
     * @param filter normalized query
     * @param root audit entity root
     * @param builder criteria factory
     */
    private static void appendTextPredicate(List<Predicate> predicates, AuditHistoryFilter filter,
            Root<AuditEntry> root, CriteriaBuilder builder) {
        if (filter.text() != null) {
            String pattern = "%" + escapeLike(filter.text().toLowerCase(Locale.ROOT)) + "%";
            predicates.add(builder.or(
                    builder.like(builder.lower(root.get("entityKey")), pattern, LIKE_ESCAPE),
                    builder.like(builder.lower(root.get("entityLabel")), pattern, LIKE_ESCAPE),
                    builder.like(builder.lower(root.get("actorName")), pattern, LIKE_ESCAPE),
                    builder.like(builder.lower(root.get("reason")), pattern, LIKE_ESCAPE)));
        }
    }

    /** Applies stable ordering without contaminating the count query.
     * @param sort public field and optional direction
     * @return order-only specification for an unsorted pageable
     */
    public static Specification<AuditEntry> orderedBy(String sort) {
        AuditSortField field = AuditSortField.field(sort);
        boolean descending = AuditSortField.isDescending(sort);
        return (root, query, builder) -> {
            Class<?> resultType = query.getResultType();
            if (Long.class.equals(resultType) || long.class.equals(resultType)) {
                return null;
            }
            List<Order> orders = new ArrayList<>();
            Expression<?> primary = root.get(field.getAttribute());
            if (field == AuditSortField.ACTOR_NAME) {
                orders.add(builder.asc(builder.selectCase()
                        .when(builder.isNull(root.get(field.getAttribute())), 1).otherwise(0)));
            }
            if (field == AuditSortField.ACTOR_NAME || field == AuditSortField.ENTITY_NAME) {
                primary = builder.lower(root.get(field.getAttribute()));
            }
            orders.add(descending ? builder.desc(primary) : builder.asc(primary));
            if (field != AuditSortField.OCCURRED_AT) {
                orders.add(builder.desc(root.get(OCCURRED_AT)));
            }
            orders.add(builder.desc(root.get("id")));
            query.orderBy(orders);
            return null;
        };
    }

    /** Escapes every LIKE metacharacter before adding partial-match wildcards.
     * @param value literal search text
     * @return escaped literal
     */
    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
