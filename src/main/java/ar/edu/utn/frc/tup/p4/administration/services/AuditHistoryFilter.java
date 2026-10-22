package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Filters over the parameter history that GET /audit and the audit export share.
 * Blank text is no filter; event types are trimmed and deduplicated.
 *
 * @param resource parameter key to match, or null
 * @param actorId author to match, or null
 * @param eventTypes event types asked for; empty means every type
 * @param from first instant, inclusive, or null
 * @param to last instant, inclusive, or null
 */
public record AuditHistoryFilter(String resource, String actorId, Set<String> eventTypes,
                                 Instant from, Instant to) {

    /** No filter at all: the whole history. */
    public static final AuditHistoryFilter NONE = new AuditHistoryFilter(null, null, Set.of(), null, null);

    /**
     * Normalizes the text and the event types and keeps the set unmodifiable.
     */
    public AuditHistoryFilter {
        resource = StringUtils.hasText(resource) ? resource.trim() : null;
        actorId = StringUtils.hasText(actorId) ? actorId.trim() : null;
        eventTypes = eventTypes == null ? Set.of() : Set.copyOf(eventTypes);
    }

    /**
     * Builds a filter from the raw values of a query.
     *
     * @param resource parameter key, possibly blank
     * @param actorId author, possibly blank
     * @param eventTypes event types as they came, possibly null or with blanks
     * @param from first instant, inclusive, or null
     * @param to last instant, inclusive, or null
     * @return the normalized filter
     */
    public static AuditHistoryFilter of(String resource, String actorId, List<String> eventTypes,
                                        Instant from, Instant to) {
        Set<String> types = eventTypes == null ? Set.of() : eventTypes.stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new AuditHistoryFilter(resource, actorId, types, from, to);
    }

    /**
     * Whether parameter changes are asked for: always without an event type filter.
     *
     * @return true when the changes belong in the result
     */
    public boolean asksForChanges() {
        return eventTypes.isEmpty() || eventTypes.contains(AuditActions.PARAMETER_CHANGED);
    }

    /**
     * Whether definition creations are asked for: always without an event type filter.
     *
     * @return true when the creations belong in the result
     */
    public boolean asksForCreations() {
        return eventTypes.isEmpty() || eventTypes.contains(AuditActions.PARAMETER_DEFINITION_CREATED);
    }

    /**
     * Whether the filter can match a history row at all: the history only
     * holds changes and creations, so other event types alone match nothing.
     *
     * @return false when the result is empty for sure
     */
    public boolean canMatch() {
        return asksForChanges() || asksForCreations();
    }
}
