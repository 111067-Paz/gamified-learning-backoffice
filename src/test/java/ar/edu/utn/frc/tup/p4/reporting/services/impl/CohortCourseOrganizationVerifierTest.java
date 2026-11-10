package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.common.exceptions.ExternalServiceUnavailableException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.reporting.configs.names.ExportNameClients;
import ar.edu.utn.frc.tup.p4.reporting.configs.names.ExportNamesProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.names.ExportNamesRestClientFactory;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01UsersClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t02.T02ClientProperties;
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
        T02ClientProperties t02 = new T02ClientProperties();
        t02.setRetryBackoffMs(0);
        ExportNameClients clients = ExportNamesRestClientFactory.create(RestClient::builder,
                gateway.baseUrl() + "/", new T01UsersClientProperties(), t02, tokenProvider);
        return new CohortCourseOrganizationVerifier(clients, new ExportNamesProperties());
    }

    private void cohortAnswer(String courseId, int status) {
        gateway.stubFor(get(urlPathEqualTo("/api/course/course-cohorts/" + courseId))
                .willReturn(aResponse().withStatus(status).withHeader("Content-Type", JSON)
                        .withBody("{\"course_base_name\":\"X\"}")));
    }

    @Test
    @DisplayName("Courses found in the organization pass, asked with its token and organization_id")
    void requireAllInOrganization_coursesFound_passes() {
        // GIVEN
        cohortAnswer(COURSE, 200);
        cohortAnswer(OTHER_COURSE, 200);

        // WHEN
        newVerifier().requireAllInOrganization(List.of(COURSE, OTHER_COURSE, COURSE),
                TestOrganizations.ORGANIZATION_ID);

        // THEN
        gateway.verify(1, getRequestedFor(urlPathEqualTo("/api/course/course-cohorts/" + COURSE))
                .withQueryParam("organization_id", equalTo(TestOrganizations.ORGANIZATION_ID.toString()))
                .withHeader("Authorization", equalTo("Bearer tok-courses")));
        gateway.verify(1, getRequestedFor(urlPathEqualTo("/api/course/course-cohorts/" + OTHER_COURSE)));
    }

    @Test
    @DisplayName("A course Courses does not know in the organization gets 403 without naming it")
    void requireAllInOrganization_courseNotFound_throwsMismatch() {
        // GIVEN
        cohortAnswer(COURSE, 200);
        cohortAnswer(OTHER_COURSE, 404);

        // WHEN
        BackofficeException exception = assertThrows(BackofficeException.class, () -> newVerifier()
                .requireAllInOrganization(List.of(COURSE, OTHER_COURSE), TestOrganizations.ORGANIZATION_ID));

        // THEN
        assertEquals(HttpStatus.FORBIDDEN, HttpStatus.valueOf(exception.getStatusCode().value()));
        assertEquals(BackofficeErrorCode.ORGANIZATION_MISMATCH, exception.getErrorCode());
        assertEquals(Map.of("field", "organization_summary.courses"), exception.getParams());
        assertThat(exception.getMessage()).doesNotContain(OTHER_COURSE);
    }

    @Test
    @DisplayName("An identifier that is not a UUID gets 403 without asking Courses")
    void requireAllInOrganization_notAUuid_throwsMismatch() {
        // WHEN
        BackofficeException exception = assertThrows(BackofficeException.class, () -> newVerifier()
                .requireAllInOrganization(List.of("not-a-uuid"), TestOrganizations.ORGANIZATION_ID));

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
                () -> newVerifier().requireAllInOrganization(List.of(COURSE), TestOrganizations.ORGANIZATION_ID));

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
                () -> newVerifier().requireAllInOrganization(List.of(COURSE), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("Without a service token it fails closed with 503")
    void requireAllInOrganization_noServiceToken_throwsUnavailable() {
        // GIVEN
        when(tokenProvider.tokenForOrganization(COURSES_AUDIENCE, COURSES_SCOPE, TestOrganizations.ORGANIZATION_ID))
                .thenThrow(new ServiceTokenException(HttpStatus.SERVICE_UNAVAILABLE, "no token", null));

        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class,
                () -> newVerifier().requireAllInOrganization(List.of(COURSE), TestOrganizations.ORGANIZATION_ID));
    }

    @Test
    @DisplayName("The fallback used while the lookups are off fails closed with 503")
    void requireAllInOrganization_lookupsOff_throwsUnavailable() {
        // WHEN / THEN
        assertThrows(ExternalServiceUnavailableException.class, () -> new UnavailableCourseOrganizationVerifier()
                .requireAllInOrganization(List.of(COURSE), TestOrganizations.ORGANIZATION_ID));
    }
}
