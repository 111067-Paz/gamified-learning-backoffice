package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Checks shared by the structured parameters that carry XP values. */
final class XpValueRules {

    /** Constants and static rules only: it must not be instantiated. */
    private XpValueRules() {
    }

    /**
     * Requires a whole XP value between 0 and the given limit.
     *
     * @param key parameter key
     * @param value the XP as sent
     * @param max highest accepted XP
     * @return the XP as a long
     */
    static long requireWholeXp(String key, Object value, long max) {
        if (!(value instanceof Number number)) {
            throw new InvalidParameterValueException("Value fields for " + key + " must be numeric");
        }
        double amount = number.doubleValue();
        if (amount != Math.floor(amount) || amount < 0 || amount > max) {
            throw new BusinessRuleViolationException(
                    "XP values for " + key + " must be whole numbers between 0 and " + max);
        }
        return number.longValue();
    }

    /**
     * Writes whole decimals (1000.0) as integers (1000), so consumers always
     * receive whole XP. Other values are kept as they came.
     *
     * @param value a number, or a map or list that holds numbers
     * @return the same structure with whole decimals written as integers
     */
    static Object wholeNumbersAsLong(Object value) {
        if (value instanceof Number number) {
            return isWholeDecimal(number) ? (Object) number.longValue() : number;
        }
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> converted = new LinkedHashMap<>();
            map.forEach((key, entry) -> converted.put(key, wholeNumbersAsLong(entry)));
            return converted;
        }
        if (value instanceof List<?> list) {
            return list.stream().map(XpValueRules::wholeNumbersAsLong).toList();
        }
        return value;
    }

    /**
     * Tells whether a decimal type holds a whole number that fits in a long.
     *
     * @param number the number to check
     * @return true for a Double, Float or BigDecimal with no decimals
     */
    private static boolean isWholeDecimal(Number number) {
        if (!(number instanceof Double || number instanceof Float || number instanceof BigDecimal)) {
            return false;
        }
        double amount = number.doubleValue();
        return amount == Math.rint(amount) && Math.abs(amount) < Long.MAX_VALUE;
    }

    /**
     * Requires a map that is not empty.
     *
     * @param key parameter key
     * @param value new value
     * @return the map
     */
    static Map<?, ?> requireNonEmptyMap(String key, Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new InvalidParameterValueException(
                    "Value format for " + key + " must be a valid JSON object or map");
        }
        if (map.isEmpty()) {
            throw new InvalidParameterValueException("Value structure for " + key + " cannot be empty");
        }
        return map;
    }
}
