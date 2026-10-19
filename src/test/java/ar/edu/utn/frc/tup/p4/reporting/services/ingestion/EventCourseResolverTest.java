package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the course lookup of the ingestion monitor (HU21, S3-19).
 */
@Tag("unit")
class EventCourseResolverTest {

    private static final String COHORT = "6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b";

    private final EventCourseResolver resolver = new EventCourseResolver(new ObjectMapper());

    @ParameterizedTest(name = "reads the course from {0}")
    @ValueSource(strings = {"id_course", "course_id", "courseId", "course_cohort_id", "courseCohortId"})
    @DisplayName("courseIdOf reads the course under every name the teams use")
    void courseIdOf_courseUnderAnyKnownName_returnsIt(String field) {
        // GIVEN
        String payload = "{\"" + field + "\": \" " + COHORT + " \", \"student_id\": \"stu-1\"}";

        // WHEN
        String courseId = resolver.courseIdOf(payload);

        // THEN
        assertThat(courseId).isEqualTo(COHORT);
    }

    @Test
    @DisplayName("courseIdOf prefers the contratos-kafka v8 name when an event carries two")
    void courseIdOf_severalNames_prefersTheV8One() {
        // GIVEN
        String payload = "{\"courseId\": \"old\", \"id_course\": \"" + COHORT + "\"}";

        // WHEN
        String courseId = resolver.courseIdOf(payload);

        // THEN
        assertThat(courseId).isEqualTo(COHORT);
    }

    @ParameterizedTest(name = "payload {0} is a platform event")
    @ValueSource(strings = {
        "{\"student_id\": \"stu-1\"}",
        "{\"id_course\": null}",
        "{\"id_course\": \"   \"}",
        "{\"id_course\": {\"id\": \"x\"}}",
        "[\"id_course\"]",
        "\"id_course\"",
        "{not json",
        "   "
    })
    @DisplayName("courseIdOf answers null, without failing, when there is no usable course")
    void courseIdOf_noUsableCourse_returnsNull(String payload) {
        // GIVEN / WHEN
        String courseId = resolver.courseIdOf(payload);

        // THEN
        assertThat(courseId).isNull();
    }

    @ParameterizedTest(name = "payload \"{0}\" is a platform event")
    @NullAndEmptySource
    @DisplayName("courseIdOf answers null for an event stored without payload")
    void courseIdOf_noPayload_returnsNull(String payload) {
        // GIVEN / WHEN
        String courseId = resolver.courseIdOf(payload);

        // THEN
        assertThat(courseId).isNull();
    }

    @Test
    @DisplayName("courseIdOf reads a numeric course id as text")
    void courseIdOf_numericCourse_returnsItsText() {
        // GIVEN
        String payload = "{\"course_id\": 42}";

        // WHEN
        String courseId = resolver.courseIdOf(payload);

        // THEN
        assertThat(courseId).isEqualTo("42");
    }
}
