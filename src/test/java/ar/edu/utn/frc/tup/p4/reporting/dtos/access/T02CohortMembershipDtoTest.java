package ar.edu.utn.frc.tup.p4.reporting.dtos.access;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Field by field reading of the course-service (T02) membership answer: every
 * snake_case name of its OpenAPI maps to its property, and anything T02 adds
 * later is ignored.
 */
@Tag("unit")
@DisplayName("T02CohortMembershipDto")
class T02CohortMembershipDtoTest {

    private static final String COHORT_ID = "11111111-1111-4111-8111-111111111111";

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    @DisplayName("Every snake_case field of the T02 answer is mapped to its property")
    void read_fullAnswer_mapsEveryField() {
        // GIVEN
        String json = "{\"course_cohort_id\":\"" + COHORT_ID + "\",\"cohort_status\":\"ARCHIVED\","
                + "\"role\":\"PROFESSOR_READ_ONLY\",\"can_read\":true,\"can_write\":false}";

        // WHEN
        T02CohortMembershipDto dto = mapper.readValue(json, T02CohortMembershipDto.class);

        // THEN
        assertEquals(COHORT_ID, dto.getCourseCohortId());
        assertEquals("ARCHIVED", dto.getCohortStatus());
        assertEquals("PROFESSOR_READ_ONLY", dto.getRole());
        assertEquals(Boolean.TRUE, dto.getCanRead());
        assertEquals(Boolean.FALSE, dto.getCanWrite());
    }

    @Test
    @DisplayName("A non member answer keeps a null role")
    void read_nonMemberAnswer_hasNullRole() {
        // GIVEN
        String json = "{\"course_cohort_id\":\"" + COHORT_ID + "\",\"role\":null,\"can_read\":false,\"can_write\":false}";

        // WHEN
        T02CohortMembershipDto dto = mapper.readValue(json, T02CohortMembershipDto.class);

        // THEN
        assertNull(dto.getRole());
        assertEquals(Boolean.FALSE, dto.getCanRead());
        assertNull(dto.getCohortStatus());
    }

    @Test
    @DisplayName("Fields that T02 adds later are ignored")
    void read_unknownFields_areIgnored() {
        // GIVEN
        String json = "{\"role\":\"PROFESSOR\",\"can_read\":true,\"added_later\":{\"x\":1}}";

        // WHEN
        T02CohortMembershipDto dto = mapper.readValue(json, T02CohortMembershipDto.class);

        // THEN
        assertEquals("PROFESSOR", dto.getRole());
        assertEquals(Boolean.TRUE, dto.getCanRead());
    }

    @Test
    @DisplayName("The camelCase names are not the wire names")
    void read_camelCaseNames_areNotMapped() {
        // GIVEN
        String json = "{\"courseCohortId\":\"" + COHORT_ID + "\",\"canRead\":true,\"role\":\"PROFESSOR\"}";

        // WHEN
        T02CohortMembershipDto dto = mapper.readValue(json, T02CohortMembershipDto.class);

        // THEN
        assertNull(dto.getCourseCohortId());
        assertNull(dto.getCanRead());
    }
}
