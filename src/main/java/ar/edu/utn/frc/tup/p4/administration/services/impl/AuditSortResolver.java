package ar.edu.utn.frc.tup.p4.administration.services.impl;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;

/**
 * Turns the {@code sort} parameter of GET /audit ({@code field[,asc|desc]}) into the order
 * of the query. The field names are the ones of the wire, not the ones of the entity.
 * Version and id always close the order, so two rows never swap places between pages.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AuditSortResolver {

    /** Newest change first: the order of the history without a sort. */
    public static final Sort NEWEST_FIRST = Sort.by(
            Sort.Order.desc("updatedAt"), Sort.Order.desc("version"), Sort.Order.desc("id"));

    /** Wire field of the instant of a change. */
    private static final String OCCURRED_AT = "occurred_at";

    /** Entity attribute behind each wire field. */
    private static final Map<String, String> ATTRIBUTES = Map.of(
            OCCURRED_AT, "updatedAt",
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
        // Within equal values the newest change comes first, whatever the direction asked for.
        return Sort.by(requested, Sort.Order.desc("updatedAt"), Sort.Order.desc("version"),
                Sort.Order.desc("id"));
    }
}
