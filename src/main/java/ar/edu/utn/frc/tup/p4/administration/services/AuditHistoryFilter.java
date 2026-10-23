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
 * Build it with {@link #of}: blank text is no filter and the event types are
 * trimmed, deduplicated and unmodifiable.
 *
 * @param resource parameter key to match, or null
 * @param actorId author to match, or null
 * @param eventTypes event types asked for; empty means every type
 * @param from first instant, inclusive, or null
 * @param to last instant, inclusive, or null
 */
@SuppressWarnings("PMD.CommentSize")
public record AuditHistoryFilter(String resource, String actorId, Set<String> eventTypes,
                                 Instant from, Instant to) {

    /** No filter at all: the whole history. */
    public static final AuditHistoryFilter NONE = of(null, null, null, null, null);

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
        return new AuditHistoryFilter(textOrNull(resource), textOrNull(actorId), Set.copyOf(types), from, to);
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

    /**
     * Trims a text filter.
     *
     * @param value the text as it came
     * @return the trimmed text, or null when it is blank
     */
    private static String textOrNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
