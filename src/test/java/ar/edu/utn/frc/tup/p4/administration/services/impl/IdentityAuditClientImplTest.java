package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.IdentityServiceException;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Unit tests for IdentityAuditClientImpl (US-03 T2).
 */
@Tag("unit")
public class IdentityAuditClientImplTest {

    private static final String PAGE_JSON = """
            {"items":[{"event_id":"evt-1","event_type":"ParameterChanged",
            "occurred_at":"2026-09-12T14:00:00Z","correlation_id":"corr-1",
            "actor_id":"usr-admin","role":"ADMIN","source":"administration-service",
            "payload":{"operation":"UPDATE_PARAMETER","resource":"PAR-01"}}],
            "total":1,"next_offset":50}
            """;

    private static final String CAMEL_CASE_PAGE_JSON = """
            {"items":[{"eventId":"evt-1","eventType":"ParameterChanged",
            "occurredAt":"2026-09-12T14:00:00Z","correlationId":"corr-1",
            "actorId":"usr-admin","role":"ADMIN","source":"administration-service",
            "payload":{"operation":"UPDATE_PARAMETER","resource":"PAR-01"}}],
            "total":1,"nextOffset":50}
            """;

    private static final String ENTRY_JSON = """
            {"event_id":"evt-1","event_type":"ParameterChanged","actor_id":"usr-admin"}
            """;

    private static final String ERROR_API_JSON = """
            {"timestamp":"2026-09-21T14:30:00.123","status":409,"error":"Conflict",
            "message":"The platform cannot be left without active administrators"}
            """;

    private static final String PROBLEM_JSON_409 = """
            {"type":"https://tpi.utn.frc/errors/last-admin","title":"Conflict","status":409,
            "detail":"The platform cannot be left without administrators","instance":"/api/users/audit"}
            """;

    private static final String PROBLEM_JSON_401 = """
            {"type":"https://tpi.utn.frc/errors/not-authenticated","title":"Unauthorized","status":401,
            "detail":"Missing or invalid credentials"}
            """;

    private static final String BEARER_TOKEN = "Bearer eyJhbGciOiJSUzI1NiJ9.payload.signature";

    private static final String REJECTED_MESSAGE = "The identity service rejected the operation";
    private static final String UPSTREAM_ERROR_MESSAGE = "The identity service answered with an error";
    private static final String CALL_REJECTED_MESSAGE = "The identity service rejected the Backoffice request";

    private MockRestServiceServer server;
    private IdentityAuditClientImpl client;
    private MockHttpServletRequest currentRequest;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://gateway.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new IdentityAuditClientImpl(builder.build());
        currentRequest = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(currentRequest));
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    private void authenticateAsAdmin() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("usr-admin", null,
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"),
                                new SimpleGrantedAuthority("SCOPE_READ_PARAMS"))));
    }

    @Test
    @DisplayName("findAuditEvents maps the snake_case {items, total, next_offset} page")
    public void findAuditEvents_withValidResponse_mapsThePage() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "50"))
                .andExpect(queryParam("offset", "0"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        AuditPageDto page = client.findAuditEvents(null);

        // THEN
        assertNotNull(page);
        assertEquals(1L, page.getTotal());
        assertEquals(50, page.getNextOffset());
        assertEquals(1, page.getItems().size());
        assertEquals("evt-1", page.getItems().get(0).getEventId());
        assertEquals("ParameterChanged", page.getItems().get(0).getEventType());
        assertEquals("corr-1", page.getItems().get(0).getCorrelationId());
        assertEquals("ADMIN", page.getItems().get(0).getRole());
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents still maps a camelCase page while T01 has not shipped snake_case")
    public void findAuditEvents_camelCaseResponse_stillMapsThePage() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withSuccess(CAMEL_CASE_PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        AuditPageDto page = client.findAuditEvents(null);

        // THEN
        assertEquals(50, page.getNextOffset());
        assertEquals("evt-1", page.getItems().get(0).getEventId());
        assertEquals("2026-09-12T14:00:00Z", page.getItems().get(0).getOccurredAt());
        assertEquals("usr-admin", page.getItems().get(0).getActorId());
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents forwards every contract filter, dates as ISO-8601 instants")
    public void findAuditEvents_withAllFilters_forwardsThemAsQueryParams() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder()
                .resource("PAR-01")
                .actorId("usr-admin")
                .eventType(List.of("ParameterChanged", " ", "RoleChanged"))
                .from(Instant.parse("2026-09-01T00:00:00Z"))
                .to(Instant.parse("2026-09-30T23:59:59Z"))
                .limit(10)
                .offset(20)
                .build();
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("resource", "PAR-01"))
                .andExpect(queryParam("actorId", "usr-admin"))
                .andExpect(queryParam("eventType", "ParameterChanged", "RoleChanged"))
                .andExpect(queryParam("from", "2026-09-01T00:00:00Z"))
                .andExpect(queryParam("to", "2026-09-30T23:59:59Z"))
                .andExpect(queryParam("limit", "10"))
                .andExpect(queryParam("offset", "20"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(query);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents caps the limit at the maximum of 100")
    public void findAuditEvents_withExcessiveLimit_capsItAtTheMaximum() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().limit(500).build();
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "100"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(query);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents uses limit 50 and offset 0 for invalid values")
    public void findAuditEvents_withInvalidValues_usesTheDefaults() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().limit(0).offset(-5).build();
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "50"))
                .andExpect(queryParam("offset", "0"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(query);

        // THEN
        server.verify();
    }

    /**
     * Anti-spoofing regression: the Gateway rebuilds the identity, so the
     * client never sends X-User-* or X-Principal-Type headers.
     */
    @Test
    @DisplayName("findAuditEvents never propagates identity headers, not even with an ADMIN")
    public void findAuditEvents_withAuthenticatedAdmin_doesNotPropagateIdentityHeaders() {
        // GIVEN
        authenticateAsAdmin();
        server.expect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_USER_ID))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_USER_ROLES))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents forwards the operator's Bearer token")
    public void findAuditEvents_withTokenInTheRequest_forwardsItToTheGateway() {
        // GIVEN
        currentRequest.addHeader(HttpHeaders.AUTHORIZATION, BEARER_TOKEN);
        server.expect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, BEARER_TOKEN))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents does not invent an Authorization header it did not receive")
    public void findAuditEvents_withoutTokenInTheRequest_sendsNoAuthorization() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents propagates the correlation of the current request")
    public void findAuditEvents_withCurrentCorrelation_propagatesIt() {
        // GIVEN
        MDC.put(GatewayAuthenticationFilter.MDC_REQUEST_ID, "corr-77");
        MDC.put(GatewayAuthenticationFilter.MDC_TRACEPARENT, "00-trace-01");
        server.expect(method(HttpMethod.GET))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_REQUEST_ID, "corr-77"))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_TRACEPARENT, "00-trace-01"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEvents generates an X-Request-Id when there is no correlation")
    public void findAuditEvents_withoutPreviousCorrelation_generatesARequestId() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_REQUEST_ID, not(emptyString())))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_TRACEPARENT))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    @Test
    @DisplayName("findAuditEventById returns the detail of the event")
    public void findAuditEventById_withValidId_returnsTheDetail() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withSuccess(ENTRY_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        AuditEntryDto entry = client.findAuditEventById("evt-1");

        // THEN
        assertNotNull(entry);
        assertEquals("evt-1", entry.getEventId());
        server.verify();
    }

    @Test
    @DisplayName("findAuditEventById rejects a blank identifier before calling T01")
    public void findAuditEventById_withBlankId_throwsIllegalArgumentException() {
        // GIVEN
        String blankId = "  ";

        // WHEN
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> client.findAuditEventById(blankId));

        // THEN
        assertEquals("The event identifier is required", thrown.getMessage());
    }

    @Test
    @DisplayName("findAuditEventById keeps a 404 from T01: that event does not exist")
    public void findAuditEventById_whenT01Answers404_keepsNotFound() {
        // GIVEN
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEventById("evt-404"));

        // THEN
        assertEquals(HttpStatus.NOT_FOUND, thrown.getStatusCode());
        assertEquals(REJECTED_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("A 404 from T01 on the history becomes 502: the collection always exists")
    public void findAuditEvents_whenT01Answers404_returnsBadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"type\":\"https://tpi.utn.frc/errors/route-not-found\",\"status\":404}"));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals("The identity service does not expose the audit history", thrown.getReason());
    }

    @Test
    @DisplayName("A 403 from T01 becomes 502 so the SPA does not treat it as a local denial")
    public void findAuditEvents_whenT01Answers403_returnsBadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals(CALL_REJECTED_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("A 401 from T01 becomes 502 and never an invalid local session")
    public void findAuditEvents_whenT01Answers401_returnsBadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(PROBLEM_JSON_401));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals(CALL_REJECTED_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("Keeps the detail of a problem+json rejection from T01")
    public void findAuditEvents_withProblemJsonFromT01_keepsTheDetail() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body(PROBLEM_JSON_409));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.CONFLICT, thrown.getStatusCode());
        assertEquals("The platform cannot be left without administrators", thrown.getReason());
    }

    @Test
    @DisplayName("Uses the generic message when the problem+json has no detail")
    public void findAuditEvents_withProblemJsonWithoutDetail_usesGenericMessage() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"type\":\"https://tpi.utn.frc/errors/invalid-filter\",\"status\":422}"));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, thrown.getStatusCode());
        assertEquals(REJECTED_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("Keeps the message of the ErrorApi returned by T01")
    public void findAuditEvents_withErrorApiFromT01_keepsTheMessage() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.CONFLICT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(ERROR_API_JSON));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.CONFLICT, thrown.getStatusCode());
        assertEquals("The platform cannot be left without active administrators", thrown.getReason());
    }

    @Test
    @DisplayName("Uses the generic message when T01 rejects without a body")
    public void findAuditEvents_withRejectionWithoutBody_usesGenericMessage() {
        // GIVEN
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, thrown.getStatusCode());
        assertEquals(REJECTED_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("A 500 from T01 becomes 502 Bad Gateway without its detail")
    public void findAuditEvents_with5xxFailure_returnsBadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals(UPSTREAM_ERROR_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("A 200 with an unreadable body becomes 502 Bad Gateway")
    public void findAuditEvents_withUnreadable2xxBody_returnsBadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withSuccess("this is not json", MediaType.TEXT_PLAIN));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals(UPSTREAM_ERROR_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("An unreachable T01 becomes 503 Service Unavailable")
    public void findAuditEvents_withUnreachableT01_returnsServiceUnavailable() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withException(new IOException("connection refused")));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, thrown.getStatusCode());
        assertEquals("The identity service is not available", thrown.getReason());
    }

    @Test
    @DisplayName("findAuditEvents still calls T01 when there is no current request context")
    public void findAuditEvents_withoutRequestContext_stillCallsT01() {
        // GIVEN there is no servlet request bound to the thread
        RequestContextHolder.resetRequestAttributes();
        server.expect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        AuditPageDto page = client.findAuditEvents(null);

        // THEN the call succeeds without a propagated Authorization header
        assertNotNull(page);
        server.verify();
    }

    @Test
    @DisplayName("A 4xx with an unreadable body falls back to the generic rejection message")
    public void findAuditEvents_withUnreadable4xxBody_usesGenericMessage() {
        // GIVEN T01 rejects with a body that cannot be parsed
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("not-json"));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN the generic message is used
        assertEquals(HttpStatus.BAD_REQUEST, thrown.getStatusCode());
        assertEquals(REJECTED_MESSAGE, thrown.getReason());
    }

    @Test
    @DisplayName("findAuditEvents keeps the limit at both the minimum and the maximum boundary")
    public void findAuditEvents_withBoundaryLimits_sendsThemUnchanged() {
        // GIVEN the smallest and the largest accepted limits
        AuditQueryDto minQuery = AuditQueryDto.builder().limit(AuditQueryDto.MIN_LIMIT).build();
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", String.valueOf(AuditQueryDto.MIN_LIMIT)))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));
        AuditQueryDto maxQuery = AuditQueryDto.builder().limit(AuditQueryDto.MAX_LIMIT).build();
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", String.valueOf(AuditQueryDto.MAX_LIMIT)))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN both boundaries are queried
        client.findAuditEvents(minQuery);
        client.findAuditEvents(maxQuery);

        // THEN both are forwarded untouched
        server.verify();
    }

    @Test
    @DisplayName("findAuditEventById rejects a null identifier before calling T01")
    public void findAuditEventById_withNullId_throwsIllegalArgumentException() {
        // WHEN the identifier is null
        IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class,
                () -> client.findAuditEventById(null));

        // THEN it is rejected before any call
        assertEquals("The event identifier is required", thrown.getMessage());
    }
}
