package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Rules of the difficulty XP parameters (PAR-01, PAR-02): a map of
 * difficulty name to the XP it grants.
 */
final class DifficultyXpRules {

    /** Highest number of difficulties of a PAR-01 or PAR-02 value. */
    static final int MAX_DIFFICULTIES = 10;

    /** Highest XP a single difficulty may grant. */
    static final long MAX_DIFFICULTY_XP = 10_000L;

    /** Name: a letter, then letters, digits or underscores (32 max). */
    private static final Pattern DIFFICULTY_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,31}");

    /** Constants and static rules only: it must not be instantiated. */
    private DifficultyXpRules() {
    }

    /**
     * Requires valid names with whole and different XP, within the limits.
     *
     * @param key parameter key
     * @param value new value
     */
    static void validate(String key, Object value) {
        Map<?, ?> map = XpValueRules.requireNonEmptyMap(key, value);
        if (map.size() > MAX_DIFFICULTIES) {
            throw new InvalidParameterValueException(
                    "Value structure for " + key + " allows at most " + MAX_DIFFICULTIES + " difficulties");
        }
        Set<Long> seenXp = new HashSet<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String name) || !DIFFICULTY_NAME.matcher(name).matches()) {
                throw new InvalidParameterValueException("Difficulty name " + entry.getKey() + " for " + key
                        + " must start with a letter and use only letters, digits or underscores (32 max)");
            }
            long xp = XpValueRules.requireWholeXp(key, entry.getValue(), MAX_DIFFICULTY_XP);
            if (!seenXp.add(xp)) {
                throw new InvalidParameterValueException(
                        "XP values for " + key + " must be different for each difficulty");
            }
        }
    }

    /**
     * Hands the XP out in ascending order, in the order the names were sent.
     *
     * @param value new value as sent
     * @return the ordered map, or the same value when it is not a map of numbers
     */
    static Object normalize(Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) {
            return value;
        }
        List<Number> xp = new ArrayList<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            Object raw = entry.getValue();
            if (!(entry.getKey() instanceof String) || !(raw instanceof Number)) {
                return value;
            }
            xp.add((Number) raw);
        }
        xp.sort(Comparator.comparingDouble(Number::doubleValue));
        Map<String, Number> ordered = new LinkedHashMap<>();
        int position = 0;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            ordered.put((String) entry.getKey(), xp.get(position));
            position++;
        }
        return ordered;
    }
}
