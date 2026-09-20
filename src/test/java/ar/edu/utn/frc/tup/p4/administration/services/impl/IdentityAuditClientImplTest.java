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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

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

    private MockRestServiceServer server;
    private IdentityAuditClientImpl client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://gateway.test");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new IdentityAuditClientImpl(builder.build());
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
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
     * La identidad del ADMIN se delega en los headers salientes.
     */
    @Test
    @DisplayName("findAuditEvents delega identidad y correlacion al Gateway")
    public void findAuditEvents_conAdminAutenticado_delegaIdentidadYCorrelacion() {
        // GIVEN
        authenticateAsAdmin();
        MDC.put(GatewayAuthenticationFilter.MDC_REQUEST_ID, "corr-77");
        MDC.put(GatewayAuthenticationFilter.MDC_TRACEPARENT, "00-trace-01");
        server.expect(method(HttpMethod.GET))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user"))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-admin"))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN"))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_REQUEST_ID, "corr-77"))
                .andExpect(header(GatewayAuthenticationFilter.HEADER_TRACEPARENT, "00-trace-01"))
                .andRespond(withSuccess(PAGE_JSON, MediaType.APPLICATION_JSON));

        // WHEN
        client.findAuditEvents(null);

        // THEN
        server.verify();
    }

    /**
     * Sin identidad local no se inventan headers de usuario.
     */
    @Test
    @DisplayName("findAuditEvents sin identidad no envia headers de usuario")
    public void findAuditEvents_sinIdentidad_noEnviaHeadersDeUsuario() {
        // GIVEN
        server.expect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_USER_ID))
                .andExpect(headerDoesNotExist(GatewayAuthenticationFilter.HEADER_TRACEPARENT))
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
     * Un rechazo 4xx de T01 conserva su estado HTTP original.
     */
    @Test
    @DisplayName("Un 403 de T01 se propaga como 403")
    public void findAuditEvents_conRechazo4xx_propagaElMismoEstado() {
        // GIVEN
        server.expect(method(HttpMethod.GET)).andRespond(withStatus(HttpStatus.FORBIDDEN));

        // WHEN
        IdentityServiceException thrown = assertThrows(IdentityServiceException.class,
                () -> client.findAuditEvents(null));

        // THEN
        assertEquals(HttpStatus.FORBIDDEN, thrown.getStatusCode());
    }

    /**
     * Un fallo 5xx de T01 se traduce a 502 Bad Gateway.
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
