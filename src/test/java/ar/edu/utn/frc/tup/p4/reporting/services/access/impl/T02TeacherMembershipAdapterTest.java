package ar.edu.utn.frc.tup.p4.reporting.services.access.impl;

import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02ClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02RestClientFactory;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Locale;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests of the teacher membership adapter against a WireMock Gateway standing in for
 * course-service (T02): who counts as teaching staff, every way the answer can be
 * a "no", and that nothing but a canonical UUID ever reaches the URL.
 */
@Tag("unit")
@DisplayName("T02TeacherMembershipAdapter")
class T02TeacherMembershipAdapterTest {

    private static final String AUDIENCE = "course-service";
    private static final String SCOPE = "course.enrollment.read";
    private static final String COURSE_ID = "11111111-1111-4111-8111-111111111111";
    private static final String TEACHER_ID = "22222222-2222-4222-8222-222222222222";
    private static final String JSON = "application/json";

    private WireMockServer gateway;
    private ServiceTokenProvider tokenProvider;
    private T02ClientProperties properties;

    @BeforeEach
    void setUp() {
        gateway = new WireMockServer(options().dynamicPort());
        gateway.start();
        tokenProvider = mock(ServiceTokenProvider.class);
        when(tokenProvider.tokenFor(AUDIENCE, SCOPE)).thenReturn("tok-1");
        properties = new T02ClientProperties();
        properties.setRetryBackoffMs(0);
    }

    @AfterEach
    void tearDown() {
        gateway.stop();
    }

    private T02TeacherMembershipAdapter newAdapter() {
        return new T02TeacherMembershipAdapter(
                T02RestClientFactory.create(RestClient.builder(),
                        gateway.baseUrl() + "/", properties, tokenProvider),
                properties);
    }

    private static String membershipUrl(String courseId) {
        return "/api/course/course-cohorts/" + courseId + "/membership";
    }

    private static String body(String role, boolean canRead, boolean canWrite, String cohortStatus) {
        String roleJson = role == null ? "null" : "\"" + role + "\"";
        return "{\"course_cohort_id\":\"" + COURSE_ID + "\",\"cohort_status\":\"" + cohortStatus
                + "\",\"role\":" + roleJson + ",\"can_read\":" + canRead + ",\"can_write\":" + canWrite + "}";
    }

    private void stubMembership(String json) {
        gateway.stubFor(get(urlPathEqualTo(membershipUrl(COURSE_ID)))
                .withQueryParam("user_id", equalTo(TEACHER_ID))
                .willReturn(aResponse().withStatus(HttpStatus.OK.value()).withHeader("Content-Type", JSON).withBody(json)));
    }

    private void stubStatus(HttpStatus status) {
        gateway.stubFor(get(urlPathEqualTo(membershipUrl(COURSE_ID)))
                .willReturn(aResponse().withStatus(status.value())));
    }

    @Test
    @DisplayName("A professor who can read the cohort is a member, asked with the service token and the user id")
    void isMember_professorWithReadAccess_returnsTrueAndAsksT02WithTokenAndUserId() {
        // GIVEN
        stubMembership(body("PROFESSOR", true, true, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertTrue(member, "a professor with can_read is a member");
        gateway.verify(1, getRequestedFor(urlPathEqualTo(membershipUrl(COURSE_ID)))
                .withQueryParam("user_id", equalTo(TEACHER_ID))
                .withHeader("Authorization", equalTo("Bearer tok-1")));
    }

    @Test
    @DisplayName("A read-only professor is a member")
    void isMember_readOnlyProfessor_returnsTrue() {
        // GIVEN
        stubMembership(body("PROFESSOR_READ_ONLY", true, false, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertTrue(member, "read only professors still read the reports of their cohort");
    }

    @Test
    @DisplayName("A professor of an archived cohort is still a member, so past reports stay readable")
    void isMember_professorOfArchivedCohort_returnsTrue() {
        // GIVEN
        stubMembership(body("PROFESSOR", true, true, "ARCHIVED"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertTrue(member, "the cohort status must not decide the membership");
    }

    @Test
    @DisplayName("A student of the cohort is not a member")
    void isMember_student_returnsFalse() {
        // GIVEN
        stubMembership(body("STUDENT", true, false, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a student can read the cohort but is not teaching staff");
    }

    @Test
    @DisplayName("The cohort GESTOR role is not a teacher role by default")
    void isMember_gestorRoleNotConfigured_returnsFalse() {
        // GIVEN
        stubMembership(body("GESTOR", true, true, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "GESTOR is not in the default teacher roles");
    }

    @Test
    @DisplayName("The cohort GESTOR role is a member when it is added to the teacher roles")
    void isMember_gestorRoleConfigured_returnsTrue() {
        // GIVEN
        properties.setTeacherRoles(List.of("PROFESSOR", "GESTOR"));
        stubMembership(body("GESTOR", true, true, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertTrue(member, "the teacher roles are configurable");
    }

    @Test
    @DisplayName("A user without role who cannot read the cohort is not a member")
    void isMember_notAMemberWithNullRole_returnsFalse() {
        // GIVEN
        stubMembership(body(null, false, false, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "T02 answers 200 with role null for a non member");
    }

    @Test
    @DisplayName("A professor role with can_read false is not a member")
    void isMember_professorWithoutReadAccess_returnsFalse() {
        // GIVEN
        stubMembership(body("PROFESSOR", false, false, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "the role alone does not grant access");
    }

    @Test
    @DisplayName("An answer without can_read is not a member")
    void isMember_canReadMissing_returnsFalse() {
        // GIVEN
        stubMembership("{\"course_cohort_id\":\"" + COURSE_ID + "\",\"role\":\"PROFESSOR\"}");

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a missing can_read is not true");
    }

    @Test
    @DisplayName("A role T02 adds later is not a teacher role")
    void isMember_unknownRole_returnsFalse() {
        // GIVEN
        stubMembership(body("TEACHING_ASSISTANT", true, false, "ACTIVE"));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "only the configured roles count");
    }

    @Test
    @DisplayName("Fields that T02 adds later are ignored")
    void isMember_answerWithUnknownFields_ignoresThemAndReturnsTrue() {
        // GIVEN
        stubMembership("{\"role\":\"PROFESSOR\",\"can_read\":true,\"new_field\":{\"a\":1}}");

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertTrue(member, "an unknown field must not break the read");
    }

    @Test
    @DisplayName("An empty answer is not a member")
    void isMember_emptyBody_returnsFalse() {
        // GIVEN
        stubMembership("");

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "no body means no confirmation");
    }

    @Test
    @DisplayName("An answer that is not JSON is not a member")
    void isMember_malformedBody_returnsFalse() {
        // GIVEN
        stubMembership("<html>bad gateway page</html>");

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a body that cannot be read fails closed");
    }

    @Test
    @DisplayName("A 403 from T02 is not a member")
    void isMember_forbidden_returnsFalse() {
        // GIVEN
        stubStatus(HttpStatus.FORBIDDEN);

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a rejected check is a no");
    }

    @Test
    @DisplayName("A 404 from T02 for a missing or inactive cohort is not a member")
    void isMember_notFound_returnsFalse() {
        // GIVEN
        stubStatus(HttpStatus.NOT_FOUND);

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "an unknown cohort has no teachers");
    }

    @Test
    @DisplayName("A token T02 keeps rejecting is renewed once and then the answer is not a member")
    void isMember_unauthorizedTwice_renewsTokenOnceAndReturnsFalse() {
        // GIVEN
        stubStatus(HttpStatus.UNAUTHORIZED);

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a 401 after the renewal fails closed");
        verify(tokenProvider).invalidate(AUDIENCE, SCOPE);
        gateway.verify(2, getRequestedFor(urlPathEqualTo(membershipUrl(COURSE_ID))));
    }

    @Test
    @DisplayName("A 500 from T02 is not a member and does not raise")
    void isMember_serverError_returnsFalse() {
        // GIVEN
        stubStatus(HttpStatus.INTERNAL_SERVER_ERROR);

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "T02 failing must never become a 500 for the professor");
    }

    @Test
    @DisplayName("A 503 followed by a good answer is retried and the professor is a member")
    void isMember_serviceUnavailableThenOk_retriesAndReturnsTrue() {
        // GIVEN
        String path = membershipUrl(COURSE_ID);
        gateway.stubFor(get(urlPathEqualTo(path)).inScenario("retry").whenScenarioStateIs(Scenario.STARTED)
                .willReturn(aResponse().withStatus(HttpStatus.SERVICE_UNAVAILABLE.value()))
                .willSetStateTo("recovered"));
        gateway.stubFor(get(urlPathEqualTo(path)).inScenario("retry").whenScenarioStateIs("recovered")
                .willReturn(aResponse().withStatus(HttpStatus.OK.value()).withHeader("Content-Type", JSON)
                        .withBody(body("PROFESSOR", true, true, "ACTIVE"))));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertTrue(member, "a read is retried once on 503");
        gateway.verify(2, getRequestedFor(urlPathEqualTo(path)));
    }

    @Test
    @DisplayName("A connection that T02 resets is not a member")
    void isMember_connectionReset_returnsFalse() {
        // GIVEN
        gateway.stubFor(get(urlPathEqualTo(membershipUrl(COURSE_ID)))
                .willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a network failure fails closed");
    }

    @Test
    @DisplayName("An answer slower than the read timeout is not a member")
    void isMember_answerSlowerThanReadTimeout_returnsFalse() {
        // GIVEN
        properties.setReadTimeoutMs(200);
        properties.setMaxReadAttempts(1);
        gateway.stubFor(get(urlPathEqualTo(membershipUrl(COURSE_ID)))
                .willReturn(aResponse().withStatus(HttpStatus.OK.value()).withHeader("Content-Type", JSON)
                        .withBody(body("PROFESSOR", true, true, "ACTIVE")).withFixedDelay(1_500)));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a timeout fails closed instead of hanging the report");
    }

    @Test
    @DisplayName("A service token that cannot be obtained is not a member and T02 is never called")
    void isMember_serviceTokenFails_returnsFalseWithoutCallingT02() {
        // GIVEN
        when(tokenProvider.tokenFor(AUDIENCE, SCOPE))
                .thenThrow(new ServiceTokenException(HttpStatus.BAD_GATEWAY, "identity refused the token", null));

        // WHEN
        boolean member = newAdapter().isMember(COURSE_ID, TEACHER_ID);

        // THEN
        assertFalse(member, "a token failure must not become a 500 for the professor");
        gateway.verify(0, anyRequestedFor(anyUrl()));
    }

    @Test
    @DisplayName("A UUID written in capital letters is accepted and sent as given")
    void isMember_uppercaseUuids_returnsTrue() {
        // GIVEN
        String upperCourse = COURSE_ID.toUpperCase(Locale.ROOT);
        gateway.stubFor(get(urlPathEqualTo(membershipUrl(upperCourse)))
                .willReturn(aResponse().withStatus(HttpStatus.OK.value()).withHeader("Content-Type", JSON)
                        .withBody(body("PROFESSOR", true, true, "ACTIVE"))));

        // WHEN
        boolean member = newAdapter().isMember(upperCourse, TEACHER_ID);

        // THEN
        assertTrue(member, "the letter case of a UUID is not part of its identity");
    }

    @ParameterizedTest(name = "course id \"{0}\" never reaches T02")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "course-1", "1-1-1-1-1", "../admin", "11111111-1111-4111-8111-11111111111g",
            "11111111-1111-4111-8111-1111111111111"})
    @DisplayName("A course id that is not a canonical UUID is not a member and T02 is not called")
    void isMember_courseIdNotACanonicalUuid_returnsFalseWithoutCallingT02(String courseId) {
        // GIVEN / WHEN
        boolean member = newAdapter().isMember(courseId, TEACHER_ID);

        // THEN
        assertFalse(member, "only a canonical UUID may be put in the URL");
        gateway.verify(0, anyRequestedFor(anyUrl()));
        verify(tokenProvider, never()).tokenFor(anyString(), anyString());
    }

    @ParameterizedTest(name = "teacher id \"{0}\" never reaches T02")
    @NullAndEmptySource
    @ValueSource(strings = {" ", "teacher-1", "1-1-1-1-1", "a&user_id=b", "22222222-2222-4222-8222-22222222222"})
    @DisplayName("A teacher id that is not a canonical UUID is not a member and T02 is not called")
    void isMember_teacherIdNotACanonicalUuid_returnsFalseWithoutCallingT02(String teacherId) {
        // GIVEN / WHEN
        boolean member = newAdapter().isMember(COURSE_ID, teacherId);

        // THEN
        assertFalse(member, "only a canonical UUID may be put in the query");
        gateway.verify(0, anyRequestedFor(anyUrl()));
        verify(tokenProvider, never()).tokenFor(anyString(), anyString());
    }
}
