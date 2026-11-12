package ar.edu.utn.frc.tup.p4.administration.services.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Shared snapshot policy for the local audit trail and Kafka publisher. */
@Component
@SuppressWarnings("PMD.AtLeastOneConstructor") // stateless: the default constructor is enough
public class AuditSnapshotSanitizer {

    /** Written instead of the value of a sensitive key. */
    public static final String MASK = "****";

    /** Key fragments whose values must not reach either audit destination. */
    private static final List<String> SENSITIVE_KEY_FRAGMENTS =
            List.of("apikey", "token", "password", "secret", "authorization", "privatekey");

    /** Normalized model-limit keys that describe configuration, not secrets. */
    private static final Set<String> ALLOWED_KEYS = Set.of("maxtokens");

    /** Logs key names only, never snapshot values. */
    private static final Logger LOG = LoggerFactory.getLogger(AuditSnapshotSanitizer.class);

    /** Copies a snapshot, masking sensitive keys at any depth.
     * @param snapshot map received from the caller, never modified
     * @param path location of the map, used in messages
     * @return the masked copy
     */
    public Map<String, Object> sanitizeMap(Map<?, ?> snapshot, String path) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : snapshot.entrySet()) {
            String key = String.valueOf(entry.getKey());
            String keyPath = path + "." + key;
            if (isSensitive(key)) {
                LOG.warn("Masked the sensitive key {} of an audit event", keyPath);
                copy.put(key, MASK);
            } else {
                copy.put(key, sanitize(entry.getValue(), keyPath));
            }
        }
        return copy;
    }

    /** Accepts plain values, maps and collections; rejects anything else.
     * @param value value of a snapshot entry
     * @param path location of the value, used in messages
     * @return the value, or a masked copy of a nested map or collection
     */
    public Object sanitize(Object value, String path) {
        if (value == null || isPlainValue(value)) {
            return value;
        }
        if (value instanceof Map<?, ?> nested) {
            return sanitizeMap(nested, path);
        }
        if (value instanceof Collection<?> items) {
            List<Object> copy = new ArrayList<>();
            for (Object item : items) {
                copy.add(sanitize(item, path));
            }
            return copy;
        }
        // An entity or a DTO may carry secrets or lazy proxies that break the
        // JSON serialization, and with it the caller's whole transaction.
        throw new IllegalArgumentException(
                "The audit event " + path + " must hold plain values, maps or lists");
    }

    /** Tells whether a value serializes as a plain JSON scalar.
     * @param value non-null value of a snapshot entry
     * @return true for text, numbers, booleans, enums, UUIDs and dates
     */
    private boolean isPlainValue(Object value) {
        return value instanceof CharSequence || value instanceof Number || value instanceof Boolean
                || value instanceof Enum<?> || value instanceof UUID || value instanceof TemporalAccessor;
    }

    /** Tells whether a key names a secret, ignoring case and separators.
     * @param key key of a snapshot entry
     * @return true when its value must be masked
     */
    private boolean isSensitive(String key) {
        String normalized = key.replaceAll("[^A-Za-z0-9]", "").toLowerCase(Locale.ROOT);
        return !ALLOWED_KEYS.contains(normalized)
                && SENSITIVE_KEY_FRAGMENTS.stream().anyMatch(normalized::contains);
    }
}
