package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks the rules of the system settings SYS-01..05 (HU19 CA2).
 */
@Tag("unit")
@DisplayName("SystemSettingRules")
class SystemSettingRulesTest {

    @Test
    @DisplayName("SYS-01..06 are known and any other key is not")
    void isKnown_systemAndOtherKeys_onlyAcceptsSys01To06() {
        // WHEN / THEN
        assertTrue(SystemSettingRules.isKnown("SYS-01"));
        assertTrue(SystemSettingRules.isKnown("SYS-05"));
        assertTrue(SystemSettingRules.isKnown("SYS-06"));
        assertFalse(SystemSettingRules.isKnown("SYS-07"));
        assertFalse(SystemSettingRules.isKnown("PAR-01"));
    }

    @Test
    @DisplayName("an unknown key is rejected")
    void toStoredValue_unknownKey_throws() {
        // WHEN
        InvalidParameterValueException exception = assertThrows(InvalidParameterValueException.class,
                () -> SystemSettingRules.toStoredValue("SYS-99", "es"));

        // THEN
        assertEquals("Unknown system setting SYS-99", exception.getMessage());
    }

    static Stream<Arguments> validTextValues() {
        return Stream.of(
                Arguments.of("SYS-01", "es"),
                Arguments.of("SYS-01", "en"),
                Arguments.of("SYS-02", "America/Argentina/Cordoba"),
                Arguments.of("SYS-02", "UTC"),
                Arguments.of("SYS-03", "dd/MM/yyyy HH:mm"),
                Arguments.of("SYS-03", "yyyy-MM-dd"),
                Arguments.of("SYS-03", "d.M.yy h:mm a"),
                Arguments.of("SYS-04", "es-AR"),
                Arguments.of("SYS-04", "en-US"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("validTextValues")
    @DisplayName("a valid text value is stored as it came")
    void toStoredValue_validText_returnsSameText(String key, String value) {
        // WHEN
        String stored = SystemSettingRules.toStoredValue(key, value);

        // THEN
        assertEquals(value, stored);
    }

    static Stream<Arguments> invalidTextValues() {
        return Stream.of(
                Arguments.of("SYS-01", "fr"),
                Arguments.of("SYS-01", "ES"),
                Arguments.of("SYS-02", "Cordoba"),
                Arguments.of("SYS-02", "+03:00"),
                Arguments.of("SYS-03", "HH:mm"),
                Arguments.of("SYS-03", "dd/MM/yyyy 'at' HH:mm"),
                Arguments.of("SYS-03", "ddd/MM/yyyy"),
                Arguments.of("SYS-03", "dd/MM/yyyy HH:mm:ss - dd/MM/yyyy HH:mm:ss"),
                Arguments.of("SYS-04", "es"),
                Arguments.of("SYS-04", "es_AR"),
                Arguments.of("SYS-04", "xx-XX"));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("invalidTextValues")
    @DisplayName("a text value that breaks its rule is rejected")
    void toStoredValue_invalidText_throws(String key, String value) {
        // WHEN / THEN
        assertThrows(InvalidParameterValueException.class, () -> SystemSettingRules.toStoredValue(key, value));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SYS-01", "SYS-02", "SYS-03", "SYS-04"})
    @DisplayName("a blank or non-text value is rejected for the text settings")
    void toStoredValue_blankOrNonText_throws(String key) {
        // WHEN / THEN
        assertThrows(InvalidParameterValueException.class, () -> SystemSettingRules.toStoredValue(key, "  "));
        assertThrows(InvalidParameterValueException.class, () -> SystemSettingRules.toStoredValue(key, null));
        assertThrows(InvalidParameterValueException.class, () -> SystemSettingRules.toStoredValue(key, 5));
    }

    static Stream<Arguments> validInstitutionalDomains() {
        return Stream.of(
                Arguments.of("institucion.edu", "[\"institucion.edu\"]"),
                Arguments.of("frc.utn.edu.ar", "[\"frc.utn.edu.ar\"]"),
                Arguments.of("institucion.edu, frc.utn.edu.ar, gmail.com",
                        "[\"institucion.edu\", \"frc.utn.edu.ar\", \"gmail.com\"]"),
                Arguments.of("  UTN.EDU.AR , frc.utn.edu.ar, utn.edu.ar ",
                        "[\"utn.edu.ar\", \"frc.utn.edu.ar\"]"),
                Arguments.of(List.of("institucion.edu", "outlook.com"),
                        "[\"institucion.edu\", \"outlook.com\"]"),
                Arguments.of(List.of("FRC.UTN.EDU.AR", "frc.utn.edu.ar", "GMAIL.COM"),
                        "[\"frc.utn.edu.ar\", \"gmail.com\"]"));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("validInstitutionalDomains")
    @DisplayName("valid institutional domains (string or list) are normalized and stored as JSON array")
    void toStoredValue_validInstitutionalDomains_returnsJsonArray(Object input, String expected) {
        // WHEN
        String stored = SystemSettingRules.toStoredValue("SYS-06", input);

        // THEN
        assertEquals(expected, stored);
    }

    static Stream<Arguments> invalidInstitutionalDomains() {
        return Stream.of(
                Arguments.of("notadomain"),
                Arguments.of("user@institucion.edu"),
                Arguments.of("http://institucion.edu"),
                Arguments.of("@gmail"),
                Arguments.of("institucion.edu, notadomain"),
                Arguments.of("institucion.edu, user@institucion.edu"),
                Arguments.of("   "),
                Arguments.of(List.of()),
                Arguments.of(List.of("institucion.edu", "notadomain")),
                Arguments.of(List.of("institucion.edu", "   ")),
                Arguments.of(List.of("   ")),
                Arguments.of(5));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidInstitutionalDomains")
    @DisplayName("invalid institutional domains are rejected with InvalidParameterValueException")
    void toStoredValue_invalidInstitutionalDomains_throws(Object input) {
        // WHEN / THEN
        assertThrows(InvalidParameterValueException.class, () -> SystemSettingRules.toStoredValue("SYS-06", input));
    }

    @Test
    @DisplayName("valid report limits are stored as snake_case JSON")
    void toStoredValue_validReportLimits_returnsJson() {
        // GIVEN
        Map<String, Object> limits = Map.of("min_days", 7, "default_days", 30, "max_days", 180);

        // WHEN
        String stored = SystemSettingRules.toStoredValue("SYS-05", limits);

        // THEN
        assertEquals("{\"min_days\": 7, \"default_days\": 30, \"max_days\": 180}", stored);
    }

    @Test
    @DisplayName("report limits accept the bounds and whole decimals")
    void toStoredValue_boundaryReportLimits_isAccepted() {
        // GIVEN
        Map<String, Object> limits = Map.of(
                "min_days", 1L, "default_days", new BigDecimal("1.0"), "max_days", 366.0);

        // WHEN
        String stored = SystemSettingRules.toStoredValue("SYS-05", limits);

        // THEN
        assertEquals("{\"min_days\": 1, \"default_days\": 1, \"max_days\": 366}", stored);
    }

    static Stream<Arguments> invalidReportLimits() {
        return Stream.of(
                Arguments.of("min above max", Map.of("min_days", 200, "default_days", 30, "max_days", 180),
                        "Value for SYS-05 must keep min_days <= default_days <= max_days"),
                Arguments.of("default above max", Map.of("min_days", 7, "default_days", 181, "max_days", 180),
                        "Value for SYS-05 must keep min_days <= default_days <= max_days"),
                Arguments.of("zero days", Map.of("min_days", 0, "default_days", 30, "max_days", 180),
                        "Value for SYS-05: min_days must be between 1 and 366"),
                Arguments.of("more than a year", Map.of("min_days", 7, "default_days", 30, "max_days", 367),
                        "Value for SYS-05: max_days must be between 1 and 366"),
                Arguments.of("a fraction", Map.of("min_days", 7.5, "default_days", 30, "max_days", 180),
                        "Value for SYS-05 needs min_days as a whole number of days"),
                Arguments.of("a missing field", Map.of("min_days", 7, "max_days", 180),
                        "Value for SYS-05 needs default_days as a whole number of days"),
                Arguments.of("text days", Map.of("min_days", "7", "default_days", 30, "max_days", 180),
                        "Value for SYS-05 needs min_days as a whole number of days"),
                Arguments.of("camelCase keys", Map.of("minDays", 7, "defaultDays", 30, "maxDays", 180),
                        "Value for SYS-05 needs min_days as a whole number of days"),
                Arguments.of("a list", List.of(7, 30, 180),
                        "Value for SYS-05 must be an object with min_days, default_days and max_days"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidReportLimits")
    @DisplayName("report limits that break the rule are rejected with the field as it travels")
    void toStoredValue_invalidReportLimits_throwsWithMessage(String scenario, Object value, String message) {
        // WHEN
        InvalidParameterValueException exception = assertThrows(InvalidParameterValueException.class,
                () -> SystemSettingRules.toStoredValue("SYS-05", value));

        // THEN
        assertEquals(message, exception.getMessage());
    }
}
