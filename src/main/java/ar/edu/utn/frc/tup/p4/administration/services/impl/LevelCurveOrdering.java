package ar.edu.utn.frc.tup.p4.administration.services.impl;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Puts the XP of the level curve (PAR-09) in ascending order. */
final class LevelCurveOrdering {

    /** Field that holds the XP of a level given as an object. */
    static final String LEVEL_XP_FIELD = "xpRequerida";

    /** Trailing number of a level key, e.g. the 2 of level_2. */
    private static final Pattern LEVEL_NUMBER = Pattern.compile("^.*?(\\d{1,6})$");

    /** Constants and static rules only: it must not be instantiated. */
    private LevelCurveOrdering() {
    }

    /**
     * Hands the XP out in ascending order to the levels, by level number.
     *
     * @param value new value as sent
     * @return the ordered curve, or the same value when it cannot be ordered
     */
    static Object normalize(Object value) {
        if (value instanceof List<?> list) {
            return normalizeList(list);
        }
        if (value instanceof Map<?, ?> map) {
            return normalizeMap(map);
        }
        return value;
    }

    /**
     * Reads the number at the end of a level key without failing.
     *
     * @param levelKey the key as sent
     * @return the level number, or null when there is none at the end
     */
    static Integer levelNumberOrNull(Object levelKey) {
        if (!(levelKey instanceof String text)) {
            return null;
        }
        Matcher matcher = LEVEL_NUMBER.matcher(text);
        return matcher.matches() ? Integer.valueOf(matcher.group(1)) : null;
    }

    /**
     * Orders a list of levels: numbers or objects with an xpRequerida field.
     *
     * @param list the levels as sent, in level order
     * @return the list with its XP sorted, or the same list if it cannot be
     */
    private static Object normalizeList(List<?> list) {
        if (list.isEmpty()) {
            return list;
        }
        List<Number> xp = new ArrayList<>();
        for (Object level : list) {
            Object raw = level instanceof Map<?, ?> levelObject ? levelObject.get(LEVEL_XP_FIELD) : level;
            if (!(raw instanceof Number)) {
                return list;
            }
            xp.add((Number) raw);
        }
        xp.sort(Comparator.comparingDouble(Number::doubleValue));
        List<Object> ordered = new ArrayList<>();
        for (int position = 0; position < list.size(); position++) {
            Object level = list.get(position);
            ordered.add(level instanceof Map<?, ?> levelObject ? withXp(levelObject, xp.get(position))
                    : xp.get(position));
        }
        return ordered;
    }

    /**
     * Copies a level object with another XP.
     *
     * @param level the level object as sent
     * @param xp the XP of the copy
     * @return the copy
     */
    private static Map<Object, Object> withXp(Map<?, ?> level, Number xp) {
        Map<Object, Object> copy = new LinkedHashMap<>(level);
        copy.put(LEVEL_XP_FIELD, xp);
        return copy;
    }

    /**
     * Orders a map of levels by the number at the end of each key.
     *
     * @param map the levels as sent, keys like level_1 or level2
     * @return the map with its XP sorted, or the same map if it cannot be
     */
    private static Object normalizeMap(Map<?, ?> map) {
        if (map.isEmpty()) {
            return map;
        }
        List<Map.Entry<Integer, String>> levels = new ArrayList<>();
        List<Number> xp = new ArrayList<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            Integer number = levelNumberOrNull(entry.getKey());
            Object raw = entry.getValue();
            if (number == null || !(raw instanceof Number)) {
                return map;
            }
            levels.add(new AbstractMap.SimpleEntry<>(number, (String) entry.getKey()));
            xp.add((Number) raw);
        }
        levels.sort(Comparator.comparingInt(Map.Entry::getKey));
        xp.sort(Comparator.comparingDouble(Number::doubleValue));
        Map<String, Number> ordered = new LinkedHashMap<>();
        for (int position = 0; position < levels.size(); position++) {
            ordered.put(levels.get(position).getValue(), xp.get(position));
        }
        return ordered;
    }
}
