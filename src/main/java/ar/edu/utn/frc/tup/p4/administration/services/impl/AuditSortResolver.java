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
 * Parses the wire sort fields of GET /audit. The combined audit service orders
 * its two sources in memory; the database helper below supports history-only queries.
 * Version and id close the history order for stable page boundaries.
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
            "entity_key", "paramKey");

    /** Wire field of the name the row shows, which no column of the history holds. */
    private static final String ENTITY_NAME = "entity_name";

    /**
     * Reads the requested wire field in a canonical form.
     * @param sort wire sort, or null or blank
     * @return lower-case field, empty for the default order
     */
    public static String field(String sort) {
        return StringUtils.hasText(sort) ? sort.trim().split(",", 2)[0].toLowerCase(Locale.ROOT) : "";
    }

    /**
     * Tells whether the sort asks for the entity name. History-only queries can
     * order it through {@link AuditHistorySpecifications}; the combined service merges in memory.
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
     * Resolves database attributes for a history-only query. Actor names and
     * source constants have no history column, so they retain newest-first here;
     * the combined service sorts those fields after merging both sources.
     *
     * @param sort field and optional direction, or null or blank for the default order
     * @return the database order, newest first for non-column fields, none for entity_name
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
