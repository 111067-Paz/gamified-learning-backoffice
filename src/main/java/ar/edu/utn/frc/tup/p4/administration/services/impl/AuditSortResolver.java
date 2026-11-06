package ar.edu.utn.frc.tup.p4.administration.services.impl;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Turns the {@code sort} parameter of GET /audit into the query order.
 * The field names are the ones of the wire, not of the entity.
 * Version and id close the order, so rows never swap places between pages.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditSortResolver {

    /** Entity attribute holding the instant of a change. */
    private static final String UPDATED_AT = "updatedAt";

    /** Newest change first: the order of the history without a sort. */
    public static final Sort NEWEST_FIRST = Sort.by(
            Sort.Order.desc(UPDATED_AT), Sort.Order.desc("version"), Sort.Order.desc("id"));

    /** Wire field of the instant of a change. */
    private static final String OCCURRED_AT = "occurred_at";

    /** Entity attribute behind each wire field. */
    private static final Map<String, String> ATTRIBUTES = Map.of(
            OCCURRED_AT, UPDATED_AT,
            "entity_key", "paramKey",
            "actor_id", "updatedBy");

    /** Wire field of the name the row shows, which no column of the history holds. */
    private static final String ENTITY_NAME = "entity_name";

    /**
     * Tells whether the sort asks for the entity name, which lives in other
     * tables and is ordered by {@link AuditHistorySpecifications}.
     *
     * @param sort field and optional direction, or null or blank
     * @return true when the field is entity_name, in any case
     */
    public static boolean ordersByEntityName(String sort) {
        String field = StringUtils.hasText(sort) ? sort.trim().split(",", 2)[0] : "";
        return ENTITY_NAME.equalsIgnoreCase(field);
    }

    /**
     * Tells whether the sort asks for a descending order.
     *
     * @param sort field and optional direction, or null or blank
     * @return true only when the direction is desc, in any case
     */
    public static boolean isDescending(String sort) {
        if (!StringUtils.hasText(sort)) {
            return false;
        }
        String[] parts = sort.trim().split(",", 2);
        return parts.length > 1 && "desc".equalsIgnoreCase(parts[1]);
    }

    /**
     * Resolves a sort parameter that already passed the pattern of the query.
     *
     * @param sort field and optional direction, or null or blank for the default order
     * @return the order, newest first without a sort, none for entity_name
     */
    public static Sort resolve(String sort) {
        if (!StringUtils.hasText(sort)) {
            return NEWEST_FIRST;
        }
        if (ordersByEntityName(sort)) {
            return Sort.unsorted();
        }
        String[] parts = sort.trim().split(",", 2);
        String attribute = ATTRIBUTES.get(parts[0].toLowerCase(Locale.ROOT));
        if (attribute == null) {
            return NEWEST_FIRST;
        }
        boolean descending = isDescending(sort);
        Sort.Order requested = descending ? Sort.Order.desc(attribute) : Sort.Order.asc(attribute);
        List<Sort.Order> orders = new ArrayList<>();
        orders.add(requested);
        // Within equal values the newest change comes first, whatever the
        // direction; the instant is not repeated when it is the sort field.
        if (!UPDATED_AT.equals(attribute)) {
            orders.add(Sort.Order.desc(UPDATED_AT));
        }
        orders.add(Sort.Order.desc("version"));
        orders.add(Sort.Order.desc("id"));
        return Sort.by(orders);
    }
}
