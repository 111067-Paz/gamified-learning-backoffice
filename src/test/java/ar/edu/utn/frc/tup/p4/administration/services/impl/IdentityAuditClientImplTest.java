package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.IdentityServiceException;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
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
import java.time.LocalDateTime;
import java.util.List;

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
public class IdentityAuditClientImplTest {

    private static final String PAGE_JSON = """
            {"items":[{"eventId":"evt-1","eventType":"ParameterChanged",
            "occurredAt":"2026-09-12T14:00:00","correlationId":"corr-1",
            "actorId":"usr-admin","role":"ADMIN","source":"administration-service",
            "payload":{"operation":"UPDATE_PARAMETER","resource":"PAR-01"}}],
            "total":1,"nextOffset":null}
            """;

    private static final String ENTRY_JSON = """
            {"eventId":"evt-1","eventType":"ParameterChanged","actorId":"usr-admin"}
            """;

    private static final String ERROR_API_JSON = """
            {"timestamp":"2026-09-21T14:30:00.123","status":409,"error":"Conflict",
            "message":"La plataforma no puede quedar con cero administradores activos"}
            """;

    private static final String PROBLEM_JSON_409 = """
            {"type":"https://tpi.utn.frc/errors/last-admin","title":"Conflict","status":409,
            "detail":"No puede quedar la plataforma sin administradores","instance":"/api/users/audit"}
            """;

    private static final String PROBLEM_JSON_401 = """
            {"type":"https://tpi.utn.frc/errors/not-authenticated","title":"Unauthorized","status":401,
            "detail":"Missing or invalid credentials"}
            """;

    private static final String BEARER_TOKEN = "Bearer eyJhbGciOiJSUzI1NiJ9.payload.signature";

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

    /**
     * La consulta mapea la respuesta paginada acordada con T01.
     */
    @Test
    @DisplayName("findAuditEvents mapea la pagina {items,total,nextOffset}")
    public void findAuditEvents_conRespuestaValida_mapeaLaPagina() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("limit", "50"))
                .andExpect(queryParam("offset", "0"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        AuditPageDto page = client.findAuditEvents(null);

        // THEN
        assertNotNull(page, "La pagina no debio ser nula");
        assertEquals(1L, page.getTotal());
        assertEquals(1, page.getItems().size());
        assertEquals("evt-1", page.getItems().get(0).getEventId());
        assertEquals("ADMIN", page.getItems().get(0).getRole());
        server.verify();
    }

    /**
     * Los filtros opcionales viajan como parametros de consulta.
     */
    @Test
    @DisplayName("findAuditEvents propaga todos los filtros del contrato")
    public void findAuditEvents_conFiltrosCompletos_losPropagaComoQueryParams() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder()
                .resource("PAR-01")
                .actorId("usr-admin")
                .eventType("ParameterChanged")
                .from(LocalDateTime.of(2026, 9, 1, 0, 0))
                .to(LocalDateTime.of(2026, 9, 30, 0, 0))
                .limit(10)
                .offset(20)
                .build();
        server.expect(method(HttpMethod.GET))
                .andExpect(queryParam("resource", "PAR-01"))
                .andExpect(queryParam("actorId", "usr-admin"))
                .andExpect(queryParam("eventType", "ParameterChanged"))
                .andExpect(queryParam("from", "2026-09-01T00:00"))
                .andExpect(queryParam("to", "2026-09-30T00:00"))
                .andExpect(queryParam("limit", "10"))
                .andExpect(queryParam("offset", "20"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(query);

        // THEN
        server.verify();
    }

    /**
     * El tamanio de pagina se acota al maximo acordado con T01.
     */
    @Test
    @DisplayName("findAuditEvents acota el limit al maximo de 100")
    public void findAuditEvents_conLimitExcesivo_loAcotaAlMaximo() {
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

    /**
     * Un limit invalido vuelve al valor por defecto del contrato.
     */
    @Test
    @DisplayName("findAuditEvents usa limit 50 y offset 0 ante valores invalidos")
    public void findAuditEvents_conValoresInvalidos_usaLosPorDefecto() {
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
     * Regresion anti-spoofing: el Gateway regenera la identidad, por lo
     * que el cliente nunca debe mandar headers X-User-* ni X-Principal-Type
     * aunque haya una identidad local establecida.
     */
    @Test
    @DisplayName("Nunca propaga headers de identidad, ni con ADMIN autenticado")
    public void findAuditEvents_conAdminAutenticado_noPropagaHeadersDeIdentidad() {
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

    /**
     * El token del operador se reenvia tal cual hacia el Gateway.
     */
    @Test
    @DisplayName("findAuditEvents reenvia el Bearer token del operador")
    public void findAuditEvents_conTokenEnElRequest_loReenviaAlGateway() {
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

    /**
     * Sin token entrante no se fabrica ninguna credencial.
     */
    @Test
    @DisplayName("findAuditEvents no inventa Authorization si no lo recibio")
    public void findAuditEvents_sinTokenEnElRequest_noEnviaAuthorization() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    /**
     * La correlacion de la peticion en curso viaja hacia el Gateway.
     */
    @Test
    @DisplayName("findAuditEvents propaga la correlacion de la peticion")
    public void findAuditEvents_conCorrelacionVigente_laPropaga() {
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

    /**
     * Sin correlacion previa se genera un identificador nuevo.
     */
    @Test
    @DisplayName("findAuditEvents genera X-Request-Id cuando no hay correlacion")
    public void findAuditEvents_sinCorrelacionPrevia_generaUnRequestId() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_REQUEST_ID,
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyString())))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_TRACEPARENT))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    /**
     * El detalle de un evento se recupera por su identificador.
     */
    @Test
    @DisplayName("findAuditEventById recupera el detalle del evento")
    public void findAuditEventById_conIdValido_retornaElDetalle() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withSuccess(ENTRY_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        AuditEntryDto entry = client.findAuditEventById("evt-1");

        // THEN
        assertNotNull(entry, "El detalle no debio ser nulo");
        assertEquals("evt-1", entry.getEventId());
        server.verify();
    }

    /**
     * Un identificador vacio se rechaza antes de salir a la red.
     */
    @Test
    @DisplayName("findAuditEventById rechaza un identificador vacio")
    public void findAuditEventById_conIdVacio_lanzaIllegalArgument() {
        // GIVEN / WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> client.findAuditEventById("  "));
    }

    /**
     * A 403 from T01 rejects the Backoffice call, not the ADMIN's session.
     */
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
        assertEquals("El servicio de identidad rechazo la solicitud del Backoffice", thrown.getReason());
    }

    /**
     * A 401 from T01 must never reach the SPA as a 401 (it would log out).
     */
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
        assertEquals("El servicio de identidad rechazo la solicitud del Backoffice", thrown.getReason());
    }

    /**
     * users-service answers problem+json: its detail reaches the SPA.
     */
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
        assertEquals("No puede quedar la plataforma sin administradores", thrown.getReason());
    }

    /**
     * A problem+json without detail falls back to the generic message.
     */
    @Test
    @DisplayName("Uses the generic message when the problem+json has no detail")
    public void findAuditEvents_withProblemJsonWithoutDetail_usesGenericMessage() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND)
                        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"type\":\"https://tpi.utn.frc/errors/route-not-found\",\"status\":404}"));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.NOT_FOUND, thrown.getStatusCode());
        assertEquals("El servicio de identidad rechazo la operacion", thrown.getReason());
    }

    /**
     * El mensaje de negocio del ErrorApi de T01 llega hasta la SPA.
     */
    @Test
    @DisplayName("Preserva el message del ErrorApi devuelto por T01")
    public void findAuditEvents_conErrorApiDeT01_preservaElMensaje() {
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
        assertEquals("La plataforma no puede quedar con cero administradores activos",
                thrown.getReason());
    }

    /**
     * Sin cuerpo en el rechazo se usa el mensaje generico propio.
     */
    @Test
    @DisplayName("Usa el mensaje generico cuando T01 rechaza sin cuerpo")
    public void findAuditEvents_conRechazoSinCuerpo_usaElMensajeGenerico() {
        // GIVEN
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, thrown.getStatusCode());
        assertEquals("El servicio de identidad rechazo la operacion", thrown.getReason());
    }

    /**
     * Un fallo 5xx de T01 se traduce a 502 sin filtrar su detalle.
     */
    @Test
    @DisplayName("Un 500 de T01 se traduce a 502 Bad Gateway")
    public void findAuditEvents_conFallo5xx_seTraduceABadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals("El servicio de identidad respondio con un error", thrown.getReason());
    }

    /**
     * Un 2xx con un cuerpo que no se puede leer tambien se traduce.
     */
    @Test
    @DisplayName("Un 200 con cuerpo ilegible se traduce a 502 Bad Gateway")
    public void findAuditEvents_conCuerpo2xxIlegible_seTraduceABadGateway() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withSuccess("esto no es json", MediaType.TEXT_PLAIN));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.BAD_GATEWAY, thrown.getStatusCode());
        assertEquals("El servicio de identidad respondio con un error", thrown.getReason());
    }

    /**
     * Si T01 es inalcanzable se responde 503 sin filtrar detalles.
     */
    @Test
    @DisplayName("T01 inalcanzable se traduce a 503 Service Unavailable")
    public void findAuditEvents_conT01Inalcanzable_seTraduceAServiceUnavailable() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andRespond(withException(new IOException("conexion rechazada")));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, thrown.getStatusCode());
    }
}
