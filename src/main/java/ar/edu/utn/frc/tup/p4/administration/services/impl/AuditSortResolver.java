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
 * Turns the {@code sort} parameter of GET /audit ({@code field[,asc|desc]}) into the order
 * of the query. The field names are the ones of the wire, not the ones of the entity.
 * Version and id always close the order, so two rows never swap places between pages.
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

    /**
     * Resolves a sort parameter that already passed the pattern of the query.
     *
     * @param sort field and optional direction, or null or blank for the default order
     * @return the order of the query, newest first when there is no sort
     */
    public static Sort resolve(String sort) {
        if (!StringUtils.hasText(sort)) {
            return NEWEST_FIRST;
        }
        String[] parts = sort.trim().split(",", 2);
        String attribute = ATTRIBUTES.get(parts[0].toLowerCase(Locale.ROOT));
        if (attribute == null) {
            return NEWEST_FIRST;
        }
        boolean descending = parts.length > 1 && "desc".equalsIgnoreCase(parts[1]);
        Sort.Order requested = descending ? Sort.Order.desc(attribute) : Sort.Order.asc(attribute);
        List<Sort.Order> orders = new ArrayList<>();
        orders.add(requested);
        // Within equal values the newest change comes first, whatever the direction asked for; the
        // instant itself is not repeated when it is the field asked for.
        if (!UPDATED_AT.equals(attribute)) {
            orders.add(Sort.Order.desc(UPDATED_AT));
        }
        orders.add(Sort.Order.desc("version"));
        orders.add(Sort.Order.desc("id"));
        return Sort.by(orders);
    }
}
