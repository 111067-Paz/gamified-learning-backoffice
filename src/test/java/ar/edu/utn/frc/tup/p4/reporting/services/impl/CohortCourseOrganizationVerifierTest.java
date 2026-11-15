package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02ClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02RestClientFactory;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests of the check that the courses of a report belong to an organization,
 * against a WireMock Gateway standing in for course-service (T02).
 */
@Tag("unit")
@DisplayName("CohortCourseOrganizationVerifier")
class CohortCourseOrganizationVerifierTest {

    private static final String COURSES_AUDIENCE = "course-service";
    private static final String COURSES_SCOPE = "course.cohorts.read";
    private static final String COURSE = "d4d4d4d4-4444-4444-8444-444444444444";
    private static final String OTHER_COURSE = "e5e5e5e5-5555-4555-8555-555555555555";
    private static final String JSON = "application/json";

    private final T02ClientProperties t02 = new T02ClientProperties();
    private WireMockServer gateway;
    private ServiceTokenProvider tokenProvider;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.tokenForOrganization(COURSES_AUDIENCE, COURSES_SCOPE, TestOrganizations.ORGANIZATION_ID))
                .thenReturn("tok-courses");
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
    }

    private CohortCourseOrganizationVerifier newVerifier() {
        t02.setRetryBackoffMs(0);
        RestClient courses = T02RestClientFactory.createForCohortVerification(RestClient.builder(),
                gateway.baseUrl() + "/", t02);
        return new CohortCourseOrganizationVerifier(courses, tokenProvider, t02);
    }

    private void cohortAnswer(String courseId, int status) {
        cohortAnswer(courseId, status, "{\"id\":\"" + courseId + "\",\"course_base_name\":\"Programacion IV\","
                + "\"status\":\"ACTIVE\",\"start_date\":\"2026-03-01\",\"end_date\":\"2026-07-31\"}");
    }

    private void cohortAnswer(String courseId, int status, String body) {
        gateway.stubFor(get(urlPathEqualTo("/api/course/course-cohorts/" + courseId))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", JSON).withBody(body)));
    }

    // A course as the front sent it: every printed field differs from what Courses answers.
    private static CourseSummaryItemDto sent(String courseId) {
        return CourseSummaryItemDto.builder()
                .id(courseId)
                .name("Nombre inventado")
                .cohort("Cohorte inventada")
                .status("DRAFT")
                .startDate(LocalDate.of(2020, 1, 1))
                .endDate(LocalDate.of(2020, 2, 1))
                .build();
    }

    @Test
    @DisplayName("Courses found in the organization pass, asked with its token and organization_id")
    void requireAllInOrganization_coursesFound_passes() {
        // GIVEN
        cohortAnswer(COURSE, 200);
        cohortAnswer(OTHER_COURSE, 200);

        // WHEN
        List<CourseSummaryItemDto> verified = newVerifier().requireAllInOrganization(
                List.of(sent(COURSE), sent(OTHER_COURSE), sent(COURSE)), TestOrganizations.ORGANIZATION_ID);

        // THEN
        assertThat(verified).extracting(CourseSummaryItemDto::getId).containsExactly(COURSE, OTHER_COURSE);
        gateway.verify(1, getRequestedFor(urlPathEqualTo("/api/course/course-cohorts/" + COURSE))
                .withQueryParam("organization_id", equalTo(TestOrganizations.ORGANIZATION_ID.toString()))
                .withHeader("Authorization", equalTo("Bearer tok-courses")));
        gateway.verify(1, getRequestedFor(urlPathEqualTo("/api/course/course-cohorts/" + OTHER_COURSE)));
    }

    @Test
    @DisplayName("The report keeps the name, status and dates Courses answers, never the ones sent")
    void requireAllInOrganization_courseFound_takesItsDataFromCourses() {
        // GIVEN
        cohortAnswer(COURSE, 200);

        // WHEN
        CourseSummaryItemDto verified = newVerifier().requireAllInOrganization(
                List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID).get(0);

        // THEN
        assertEquals(COURSE, verified.getId());
        assertEquals("Programacion IV", verified.getName());
        assertNull(verified.getCohort());
        assertEquals("ACTIVE", verified.getStatus());
        assertEquals(LocalDate.of(2026, 3, 1), verified.getStartDate());
        assertEquals(LocalDate.of(2026, 7, 31), verified.getEndDate());
    }

    @Test
    @DisplayName("The display name of the cohort settings is preferred to the course name")
    void requireAllInOrganization_cohortWithDisplayName_takesTheDisplayName() {
        // GIVEN
        cohortAnswer(COURSE, 200, "{\"course_base_name\":\"Programacion IV\",\"status\":\"ACTIVE\","
                + "\"settings\":{\"display_name\":\"  Programacion IV - Comision A  \"}}");

        // WHEN
        CourseSummaryItemDto verified = newVerifier().requireAllInOrganization(
                List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID).get(0);

        // THEN
        assertEquals("Programacion IV - Comision A", verified.getName());
    }

    @Test
    @DisplayName("A course Courses does not know in the organization gets 403 without naming it")
    void requireAllInOrganization_courseNotFound_throwsMismatch() {
        // GIVEN
        cohortAnswer(COURSE, 200);
        cohortAnswer(OTHER_COURSE, 404, "{\"status\":404,\"code\":\"COURSE_COHORT_NOT_FOUND\"}");

        // WHEN
        BackofficeException exception = assertThrows(BackofficeException.class, () -> newVerifier()
                .requireAllInOrganization(List.of(sent(COURSE), sent(OTHER_COURSE)),
                        TestOrganizations.ORGANIZATION_ID));

        // THEN
        assertEquals(HttpStatus.FORBIDDEN, HttpStatus.valueOf(exception.getStatusCode().value()));
        assertEquals(BackofficeErrorCode.ORGANIZATION_MISMATCH, exception.getErrorCode());
        assertEquals(Map.of("field", "organization_summary.courses"), exception.getParams());
        assertThat(exception.getMessage()).doesNotContain(OTHER_COURSE);
    }

    @ParameterizedTest(name = "A 404 with body {0} gets 503")
    @ValueSource(strings = {"{\"status\":404,\"code\":\"ROUTE_NOT_FOUND\"}", "{\"status\":404}", "not json", ""})
    @DisplayName("A 404 that is not a missing cohort (Gateway, unknown route) fails closed with 503")
    void requireAllInOrganization_otherNotFound_throwsUnavailable(String body) {
        // GIVEN
        cohortAnswer(COURSE, 404, body);

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class, () -> newVerifier()
                .requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("A success without a body fails closed with 503")
    void requireAllInOrganization_emptyAnswer_throwsUnavailable() {
        // GIVEN
        gateway.stubFor(get(urlPathEqualTo("/api/course/course-cohorts/" + COURSE))
                .willReturn(aResponse().withStatus(200)));

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class, () -> newVerifier()
                .requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("An identifier that is not a UUID gets 403 without asking Courses")
    void requireAllInOrganization_notAUuid_throwsMismatch() {
        // WHEN
        BackofficeException exception = assertThrows(BackofficeException.class, () -> newVerifier()
                .requireAllInOrganization(List.of(sent("not-a-uuid")), TestOrganizations.ORGANIZATION_ID));

        // THEN
        assertEquals(BackofficeErrorCode.ORGANIZATION_MISMATCH, exception.getErrorCode());
        assertThat(gateway.getAllServeEvents()).isEmpty();
    }

    @ParameterizedTest(name = "Courses answering {0} gets 503")
    @ValueSource(ints = {401, 403, 429, 500, 503})
    @DisplayName("Courses rejecting or failing fails closed with 503")
    void requireAllInOrganization_courseServiceFails_throwsUnavailable(int status) {
        // GIVEN
        cohortAnswer(COURSE, status);

        // WHEN
        ExternalServiceUnavailableException exception = assertThrows(ExternalServiceUnavailableException.class,
                () -> newVerifier().requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID));

        // THEN
        assertEquals(HttpStatusCode.valueOf(503), exception.getStatusCode());
    }

    @Test
    @DisplayName("A dropped connection fails closed with 503")
    void requireAllInOrganization_connectionReset_throwsUnavailable() {
        // GIVEN
        gateway.stubFor(get(urlPathEqualTo("/api/course/course-cohorts/" + COURSE))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class,
                () -> newVerifier().requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("Without a service token it fails closed with 503")
    void requireAllInOrganization_noServiceToken_throwsUnavailable() {
        // GIVEN
        when(tokenProvider.tokenForOrganization(COURSES_AUDIENCE, COURSES_SCOPE, TestOrganizations.ORGANIZATION_ID))
                .thenThrow(new ServiceTokenException(HttpStatus.SERVICE_UNAVAILABLE, "no token", null));

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class,
                () -> newVerifier().requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID));
    }

    // ---- readOrganizationCourses: the platform report, which no caller listed --------------

    @Test
    @DisplayName("The registered courses are read once each, with what Courses answers")
    void readOrganizationCourses_coursesFound_returnsTheirData() {
        // GIVEN
        cohortAnswer(COURSE, 200);
        cohortAnswer(OTHER_COURSE, 200);

        // WHEN
        List<CourseSummaryItemDto> read = newVerifier().readOrganizationCourses(
                List.of(COURSE, OTHER_COURSE, COURSE), TestOrganizations.ORGANIZATION_ID);

        // THEN
        assertThat(read).extracting(CourseSummaryItemDto::getId).containsExactly(COURSE, OTHER_COURSE);
        assertEquals("Programacion IV", read.get(0).getName());
        gateway.verify(1, getRequestedFor(urlPathEqualTo("/api/course/course-cohorts/" + COURSE))
                .withQueryParam("organization_id", equalTo(TestOrganizations.ORGANIZATION_ID.toString()))
                .withHeader("Authorization", equalTo("Bearer tok-courses")));
    }

    @Test
    @DisplayName("A registered course Courses no longer has in the organization is left out, not refused")
    void readOrganizationCourses_cohortNotFound_isLeftOut() {
        // GIVEN
        cohortAnswer(COURSE, 200);
        cohortAnswer(OTHER_COURSE, 404, "{\"status\":404,\"code\":\"COURSE_COHORT_NOT_FOUND\"}");

        // WHEN
        List<CourseSummaryItemDto> read = newVerifier().readOrganizationCourses(
                List.of(COURSE, OTHER_COURSE), TestOrganizations.ORGANIZATION_ID);

        // THEN
        assertThat(read).extracting(CourseSummaryItemDto::getId).containsExactly(COURSE);
    }

    @Test
    @DisplayName("A registered id that is not a UUID is skipped without asking Courses")
    void readOrganizationCourses_notAUuid_isSkipped() {
        // WHEN
        List<CourseSummaryItemDto> read = newVerifier().readOrganizationCourses(
                List.of("legacy-course"), TestOrganizations.ORGANIZATION_ID);

        // THEN
        assertThat(read).isEmpty();
        gateway.verify(0, getRequestedFor(urlPathEqualTo("/api/course/course-cohorts/legacy-course")));
    }

    @Test
    @DisplayName("A 404 that is not a missing cohort fails closed with 503 for the platform report too")
    void readOrganizationCourses_gatewayNotFound_throwsUnavailable() {
        // GIVEN
        cohortAnswer(COURSE, 404, "{\"status\":404,\"code\":\"ROUTE_NOT_FOUND\"}");

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class, () -> newVerifier()
                .readOrganizationCourses(List.of(COURSE), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("Courses down fails closed with 503 for the platform report")
    void readOrganizationCourses_courseServiceFails_throwsUnavailable() {
        // GIVEN
        cohortAnswer(COURSE, 500, "{}");

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class, () -> newVerifier()
                .readOrganizationCourses(List.of(COURSE), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("Extracts operational T02 root and settings metadata into CourseSummaryItemDto")
    void requireAllInOrganization_richT02Payload_extractsOperationalMetadata() {
        // GIVEN
        cohortAnswer(COURSE, 200, """
                {
                  "id": "%s",
                  "course_base_id": "base-1",
                  "course_base_name": "Programacion IV",
                  "status": "ACTIVE",
                  "start_date": "2026-08-01",
                  "end_date": "2026-12-05",
                  "ai_enabled": true,
                  "authoring_enabled": true,
                  "calibration_status": "APPROVED",
                  "settings": {
                    "displayName": "Comision 2W2",
                    "modality": "HYBRID",
                    "visibility": "PUBLIC",
                    "enrollmentStartDate": "2026-07-01",
                    "enrollmentDeadline": "2026-07-31",
                    "maxStudents": 45,
                    "gitOrganization": "utn-frc-tup"
                  }
                }
                """.formatted(COURSE));

        // WHEN
        CourseSummaryItemDto verified = newVerifier()
                .requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID)
                .get(0);

        // THEN
        assertEquals("Programacion IV", verified.getSubjectName());
        assertEquals("Comision 2W2", verified.getCohortLabel());
        assertEquals("Comision 2W2", verified.getName());
        assertEquals("HYBRID", verified.getModality());
        assertEquals("PUBLIC", verified.getVisibility());
        assertEquals(LocalDate.of(2026, 7, 1), verified.getEnrollmentStartDate());
        assertEquals(LocalDate.of(2026, 7, 31), verified.getEnrollmentDeadline());
        assertEquals(45, verified.getMaxStudents());
        assertEquals(Boolean.TRUE, verified.getAiEnabled());
        assertEquals(Boolean.TRUE, verified.getAuthoringEnabled());
        assertEquals("APPROVED", verified.getCalibrationStatus());
        assertEquals("utn-frc-tup", verified.getGitOrganization());
    }

    @Test
    @DisplayName("Accepts snake_case settings aliases and degrades invalid optional settings cleanly")
    void requireAllInOrganization_snakeCaseAndInvalidOptionalSettings_degradesCleanly() {
        // GIVEN
        cohortAnswer(COURSE, 200, """
                {
                  "course_base_name": "Algoritmos",
                  "status": "DRAFT",
                  "start_date": "2026-08-10",
                  "end_date": "2026-12-10",
                  "ai_enabled": false,
                  "settings": {
                    "enrollment_start_date": "not-a-date",
                    "enrollment_deadline": "2026-08-05T23:59:00Z",
                    "max_students": "not-a-number",
                    "github_organization": "algoritmos-org"
                  }
                }
                """);

        // WHEN
        CourseSummaryItemDto verified = newVerifier()
                .requireAllInOrganization(List.of(sent(COURSE)), TestOrganizations.ORGANIZATION_ID)
                .get(0);

        // THEN
        assertEquals("Algoritmos", verified.getSubjectName());
        assertNull(verified.getCohortLabel());
        assertNull(verified.getEnrollmentStartDate());
        assertEquals(LocalDate.of(2026, 8, 5), verified.getEnrollmentDeadline());
        assertNull(verified.getMaxStudents());
        assertEquals(Boolean.FALSE, verified.getAiEnabled());
        assertEquals("algoritmos-org", verified.getGitOrganization());
    }
}
