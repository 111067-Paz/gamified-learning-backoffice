package ar.edu.utn.frc.tup.p4.administration.controllers.audit;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.IdentityServiceException;
import ar.edu.utn.frc.tup.p4.administration.services.IdentityAuditClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests of the administrative audit endpoint (S2 2.2 and 2.5).
 * Requests go through the real Gateway filter, SecurityConfig and the
 * ErrorApi handlers; only the T01 client is mocked, because T01 has not
 * published GET /api/users/audit yet.
 */
@Tag("integration")
@SpringBootTest(properties = {
        // Gateway v3 prefixes, pinned here because the shared test properties
        // do not define them and several controllers map them without default.
        "app.api.private-path=/api/backoffice",
        "app.api.public-path=/api/backoffice/public"})
class AdministrativeAuditControllerTest {

    private static final String ADMIN_ID = "usr-admin-1";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private Environment environment;

    /** T01 client behind the controller, mocked at the contract boundary. */
    @MockitoBean
    private IdentityAuditClient identityAuditClient;

    private MockMvc mockMvc;

    @BeforeEach
    void setUpMockMvc() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    /** Resolves the controller path so the test follows app.api.private-path. */
    private String auditPath() {
        RequestMapping mapping = AdministrativeAuditController.class.getAnnotation(RequestMapping.class);
        return environment.resolveRequiredPlaceholders(mapping.value()[0]);
    }

    private MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder request, String role) {
        return request
                .header("X-Principal-Type", "user")
                .header("X-User-Id", "usr-" + role.toLowerCase())
                .header("X-User-Roles", role);
    }

    private MockHttpServletRequestBuilder getAuditAs(String role) {
        return asUser(get(auditPath()), role);
    }

    private AuditPageDto samplePage() {
        AuditEntryDto entry = AuditEntryDto.builder()
                .eventId("evt-1")
                .eventType("PARAMETER_CHANGED")
                .occurredAt("2026-09-26T15:00:00Z")
                .actorId(ADMIN_ID)
                .role("ADMIN")
                .source("tema-12-backoffice-service")
                .payload(Map.of("resource", "PAR-13"))
                .build();
        return AuditPageDto.builder().items(List.of(entry)).total(1L).nextOffset(null).build();
    }

    private AuditQueryDto capturedQuery() {
        ArgumentCaptor<AuditQueryDto> captor = ArgumentCaptor.forClass(AuditQueryDto.class);
        verify(identityAuditClient).findAuditEvents(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("GET audit as ADMIN returns the T01 page and forwards every filter")
    void findAuditEvents_asAdminWithFilters_returnsPageAndForwardsQuery() throws Exception {
        // GIVEN
        when(identityAuditClient.findAuditEvents(any(AuditQueryDto.class))).thenReturn(samplePage());
        MockHttpServletRequestBuilder request = getAuditAs("ADMIN")
                .param("resource", "PAR-13")
                .param("actorId", ADMIN_ID)
                .param("eventType", "PARAMETER_CHANGED")
                .param("from", "2026-09-26T00:00:00Z")
                .param("to", "2026-09-27T23:59:59Z")
                .param("limit", "20")
                .param("offset", "40");

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].event_id").value("evt-1"))
                .andExpect(jsonPath("$.items[0].event_type").value("PARAMETER_CHANGED"))
                .andExpect(jsonPath("$.items[0].payload.resource").value("PAR-13"))
                .andExpect(jsonPath("$.total").value(1));
        AuditQueryDto query = capturedQuery();
        assertEquals("PAR-13", query.getResource());
        assertEquals(ADMIN_ID, query.getActorId());
        assertEquals("PARAMETER_CHANGED", query.getEventType());
        assertEquals(Instant.parse("2026-09-26T00:00:00Z"), query.getFrom());
        assertEquals(Instant.parse("2026-09-27T23:59:59Z"), query.getTo());
        assertEquals(20, query.getLimit());
        assertEquals(40, query.getOffset());
    }

    @Test
    @DisplayName("GET audit accepts dates with an explicit offset and keeps the instant")
    void findAuditEvents_withOffsetDate_convertsItToTheSameInstant() throws Exception {
        // GIVEN
        when(identityAuditClient.findAuditEvents(any(AuditQueryDto.class))).thenReturn(samplePage());
        MockHttpServletRequestBuilder request = getAuditAs("ADMIN").param("from", "2026-09-26T12:00:00-03:00");

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isOk());
        assertEquals(Instant.parse("2026-09-26T15:00:00Z"), capturedQuery().getFrom());
    }

    @Test
    @DisplayName("GET audit as ADMIN without filters leaves the defaults to the T01 client")
    void findAuditEvents_asAdminWithoutFilters_forwardsEmptyQuery() throws Exception {
        // GIVEN
        when(identityAuditClient.findAuditEvents(any(AuditQueryDto.class))).thenReturn(samplePage());

        // WHEN
        ResultActions result = mockMvc.perform(getAuditAs("ADMIN"));

        // THEN
        result.andExpect(status().isOk());
        AuditQueryDto query = capturedQuery();
        assertNull(query.getResource());
        assertNull(query.getFrom());
        assertNull(query.getLimit());
        assertNull(query.getOffset());
    }

    @ParameterizedTest(name = "GET audit as {0} is rejected with 403")
    @ValueSource(strings = {"PROFESSOR", "STUDENT", "GESTOR"})
    @DisplayName("GET audit with a non-ADMIN person role returns 403 ErrorApi without calling T01")
    void findAuditEvents_asNonAdminRole_returns403(String role) throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = getAuditAs(role);

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.message").value("Access denied: insufficient permissions"));
        verifyNoInteractions(identityAuditClient);
    }

    @Test
    @DisplayName("GET audit as a microservice with MS and a scope returns 403")
    void findAuditEvents_asService_returns403() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = get(auditPath())
                .header("X-Principal-Type", "service")
                .header("X-Service-Id", "challenge-service")
                .header("X-Service-Scopes", "MS,READ_PARAMS");

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        verifyNoInteractions(identityAuditClient);
    }

    @Test
    @DisplayName("GET audit without Gateway identity headers returns 401 ErrorApi")
    void findAuditEvents_withoutHeaders_returns401() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = get(auditPath());

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Missing or invalid credentials"));
        verifyNoInteractions(identityAuditClient);
    }

    @Test
    @DisplayName("GET audit returns 503 ErrorApi when T01 is unreachable")
    void findAuditEvents_whenT01Unavailable_returns503() throws Exception {
        // GIVEN
        when(identityAuditClient.findAuditEvents(any(AuditQueryDto.class))).thenThrow(
                new IdentityServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                        "The identity service is not available",
                        new ResourceAccessException("connection refused")));

        // WHEN
        ResultActions result = mockMvc.perform(getAuditAs("ADMIN"));

        // THEN
        result.andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"))
                .andExpect(jsonPath("$.message").value("The identity service is not available"));
    }

    @Test
    @DisplayName("GET audit returns 502, never 401, when T01 rejects the Backoffice call")
    void findAuditEvents_whenT01RejectsTheCall_returns502() throws Exception {
        // GIVEN
        when(identityAuditClient.findAuditEvents(any(AuditQueryDto.class))).thenThrow(
                new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                        "The identity service rejected the Backoffice request", null));

        // WHEN
        ResultActions result = mockMvc.perform(getAuditAs("ADMIN"));

        // THEN
        result.andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502))
                .andExpect(jsonPath("$.message").value("The identity service rejected the Backoffice request"));
    }

    @ParameterizedTest(name = "{0}={1} returns 400")
    @CsvSource({
            "from, not-a-date, Parameter from has an invalid format",
            "from, 2026-09-26T00:00:00, Parameter from has an invalid format",
            "limit, many, Parameter limit has an invalid format",
            "limit, 0, limit must be between 1 and 100",
            "limit, 101, limit must be between 1 and 100",
            "offset, -1, offset must be zero or positive"})
    @DisplayName("GET audit with an invalid filter returns 400 ErrorApi without calling T01")
    void findAuditEvents_withInvalidFilter_returns400(String name, String value, String message) throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = getAuditAs("ADMIN").param(name, value);

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(message));
        verifyNoInteractions(identityAuditClient);
    }

    @ParameterizedTest(name = "limit={0} is accepted")
    @ValueSource(strings = {"1", "100"})
    @DisplayName("GET audit accepts the limit boundaries")
    void findAuditEvents_withLimitBoundary_returns200(String limit) throws Exception {
        // GIVEN
        when(identityAuditClient.findAuditEvents(any(AuditQueryDto.class))).thenReturn(samplePage());

        // WHEN
        ResultActions result = mockMvc.perform(getAuditAs("ADMIN").param("limit", limit));

        // THEN
        result.andExpect(status().isOk());
        assertEquals(Integer.valueOf(limit), capturedQuery().getLimit());
    }

    @Test
    @DisplayName("POST on the audit history returns 405 ErrorApi with the Allow header")
    void postAudit_asAdmin_returns405() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = asUser(post(auditPath()), "ADMIN");

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, "GET"))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.message").value("HTTP method POST is not supported by this resource"));
        verifyNoInteractions(identityAuditClient);
    }

    @Test
    @DisplayName("An authenticated request to a route that does not exist returns 404 ErrorApi, not 500")
    void unknownRoute_asAdmin_returns404() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = asUser(get(auditPath() + "-unknown"), "ADMIN");

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"));
    }
}
