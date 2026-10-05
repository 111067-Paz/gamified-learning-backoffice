package ar.edu.utn.frc.tup.p4.administration.entities;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests of the symmetric JSON converter of the parameter value.
 */
@Tag("unit")
@DisplayName("JsonValueConverter")
class JsonValueConverterTest {

    private final JsonValueConverter converter = new JsonValueConverter();

    @Test
    @DisplayName("a number round-trips as the same Java number")
    void number_roundTrips_unchanged() {
        // GIVEN a plain number

        // WHEN it is serialized and parsed back
        Object value = converter.convertToEntityAttribute(converter.convertToDatabaseColumn(5));

        // THEN the number is preserved
        assertEquals(5, value);
    }

    @Test
    @DisplayName("a map round-trips as the same shape")
    void map_roundTrips_unchanged() {
        // GIVEN a JSON object

        // WHEN it is serialized and parsed back
        Object value = converter.convertToEntityAttribute(
                converter.convertToDatabaseColumn(Map.of("average", 5, "dimension", 10)));

        // THEN the shape is preserved
        assertEquals(Map.of("average", 5, "dimension", 10), value);
    }

    @Test
    @DisplayName("a null value stays null")
    void nullValue_roundTrips_null() {
        // GIVEN a null value

        // WHEN it is converted

        // THEN null is kept
        assertNull(converter.convertToDatabaseColumn(null));
        assertNull(converter.convertToEntityAttribute(null));
    }

    @Test
    @DisplayName("an invalid JSON text is rejected")
    void invalidJson_parsing_fails() {
        // GIVEN a text that is not JSON

        // WHEN it is parsed

        // THEN an IllegalArgumentException is raised
        assertThrows(IllegalArgumentException.class,
                () -> converter.convertToEntityAttribute("not-json"));
    }
}