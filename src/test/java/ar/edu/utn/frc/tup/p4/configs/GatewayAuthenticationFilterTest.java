package ar.edu.utn.frc.tup.p4.configs;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for GatewayAuthenticationFilter (US-03 T1).
 */
public class GatewayAuthenticationFilterTest {

    private GatewayAuthenticationFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        filter = new GatewayAuthenticationFilter(new GatewayTrustProperties());
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        SecurityContextHolder.clearContext();
    }

    private GatewayAuthenticationFilter filterWithSecret(String secret) {
        GatewayTrustProperties properties = new GatewayTrustProperties();
        properties.setSharedSecret(secret);
        return new GatewayAuthenticationFilter(properties);
    }

    private void givenAdminHeaders() {
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-admin");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN");
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    /**
     * Un ADMIN propagado por el Gateway queda autenticado localmente.
     */
    @Test
    @DisplayName("Usuario ADMIN del Gateway obtiene ROLE_ADMIN")
    public void doFilter_conUsuarioAdmin_autenticaConRolAdmin() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-admin-8831");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "El borde debio autenticar al ADMIN");
        assertEquals("usr-admin-8831", authentication.getName());
        assertEquals(Set.of("ROLE_ADMIN"), authorities(authentication));
        assertTrue(authentication.isAuthenticated());
    }

    /**
     * El rol AUDITOR no existe en el contrato cerrado con T01.
     */
    @Test
    @DisplayName("Rol inexistente AUDITOR no autentica")
    public void doFilter_conRolNoReconocido_noAutentica() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-1");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "AUDITOR");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Los roles desconocidos se descartan sin anular a los validos.
     */
    @Test
    @DisplayName("Roles mixtos conservan solo los reconocidos")
    public void doFilter_conRolesMixtos_conservaSoloLosValidos() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-2");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN,AUDITOR,PROFESOR");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "Los roles validos debieron sobrevivir");
        assertEquals(Set.of("ROLE_ADMIN", "ROLE_PROFESOR"), authorities(authentication));
    }

    /**
     * Sin tipo de actor la peticion sigue siendo anonima.
     */
    @Test
    @DisplayName("Sin X-Principal-Type no hay identidad local")
    public void doFilter_sinHeaderDeTipoDeActor_noAutentica() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-3");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Un juego de headers incompleto se rechaza por completo.
     */
    @Test
    @DisplayName("Usuario sin X-User-Id no autentica")
    public void doFilter_conUsuarioSinIdentificador_noAutentica() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Un microservicio obtiene ROLE_MS mas sus scopes declarados.
     */
    @Test
    @DisplayName("Microservicio obtiene ROLE_MS y sus scopes")
    public void doFilter_conMicroservicioYScopes_autenticaConRolMsYScopes() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "service");
        request.addHeader(GatewayAuthenticationFilter.HEADER_SERVICE_ID, "challenge-service");
        request.addHeader(GatewayAuthenticationFilter.HEADER_SERVICE_SCOPES, "READ_PARAMS");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "El borde debio autenticar al microservicio");
        assertEquals("challenge-service", authentication.getName());
        assertEquals(Set.of("ROLE_MS", "SCOPE_READ_PARAMS"), authorities(authentication));
    }

    /**
     * Un microservicio sin identificador no obtiene identidad.
     */
    @Test
    @DisplayName("Microservicio sin X-Service-Id no autentica")
    public void doFilter_conMicroservicioSinIdentificador_noAutentica() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "service");
        request.addHeader(GatewayAuthenticationFilter.HEADER_SERVICE_SCOPES, "READ_PARAMS");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Un tipo de actor fuera del contrato se descarta.
     */
    @Test
    @DisplayName("Tipo de actor desconocido no autentica")
    public void doFilter_conTipoDeActorDesconocido_noAutentica() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "robot");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "usr-4");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, "ADMIN");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Los valores del header se normalizan antes de compararse.
     */
    @Test
    @DisplayName("Roles en minuscula y con espacios se normalizan")
    public void doFilter_conRolesEnMinusculaYEspacios_normalizaLasAutoridades() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "User");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, " usr-5 ");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ROLES, " admin , profesor ");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "La normalizacion debio permitir autenticar");
        assertEquals("usr-5", authentication.getName());
        assertEquals(Set.of("ROLE_ADMIN", "ROLE_PROFESOR"), authorities(authentication));
    }

    /**
     * La correlacion viaja por el MDC y se limpia al terminar.
     */
    @Test
    @DisplayName("Correlacion se propaga al MDC y se limpia despues")
    public void doFilter_conHeadersDeCorrelacion_losPropagaAlMdcYLuegoLimpia() throws Exception {
        // GIVEN
        String traceparent = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        request.addHeader(GatewayAuthenticationFilter.HEADER_REQUEST_ID, "c7b2377a-6bdf");
        request.addHeader(GatewayAuthenticationFilter.HEADER_TRACEPARENT, traceparent);
        String[] captured = new String[2];
        FilterChain capturingChain = (req, res) -> {
            captured[0] = MDC.get(GatewayAuthenticationFilter.MDC_REQUEST_ID);
            captured[1] = MDC.get(GatewayAuthenticationFilter.MDC_TRACEPARENT);
        };

        // WHEN
        filter.doFilter(request, response, capturingChain);

        // THEN
        assertEquals("c7b2377a-6bdf", captured[0]);
        assertEquals(traceparent, captured[1]);
        assertNull(MDC.get(GatewayAuthenticationFilter.MDC_REQUEST_ID));
        assertNull(MDC.get(GatewayAuthenticationFilter.MDC_TRACEPARENT));
    }

    /**
     * El filtro nunca corta la cadena, aun sin identidad valida.
     */
    @Test
    @DisplayName("La cadena continua aunque no haya identidad")
    public void doFilter_sinIdentidad_continuaLaCadena() throws Exception {
        // GIVEN
        MockFilterChain chain = new MockFilterChain();

        // WHEN
        filter.doFilter(request, response, chain);

        // THEN
        assertNotNull(chain.getRequest(), "La peticion debio seguir la cadena");
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Con secreto configurado y header correcto, el borde confia.
     */
    @Test
    @DisplayName("Con secreto compartido correcto se autentica")
    public void doFilter_conSecretoCorrecto_autentica() throws Exception {
        // GIVEN
        givenAdminHeaders();
        request.addHeader("X-Gateway-Auth", "s3cr3t");

        // WHEN
        filterWithSecret("s3cr3t").doFilter(request, response, new MockFilterChain());

        // THEN
        assertNotNull(SecurityContextHolder.getContext().getAuthentication(),
                "El origen acreditado debio permitir autenticar");
    }

    /**
     * Sin el header del secreto la identidad se descarta por completo.
     */
    @Test
    @DisplayName("Con secreto configurado y header ausente no autentica")
    public void doFilter_conSecretoConfiguradoYSinHeader_noAutentica() throws Exception {
        // GIVEN
        givenAdminHeaders();

        // WHEN
        filterWithSecret("s3cr3t").doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication(),
                "Sin acreditar origen no debe confiarse en los headers");
    }

    /**
     * Un secreto incorrecto no habilita la suplantacion de identidad.
     */
    @Test
    @DisplayName("Con secreto incorrecto no autentica")
    public void doFilter_conSecretoIncorrecto_noAutentica() throws Exception {
        // GIVEN
        givenAdminHeaders();
        request.addHeader("X-Gateway-Auth", "otro-secreto");

        // WHEN
        filterWithSecret("s3cr3t").doFilter(request, response, new MockFilterChain());

        // THEN
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    /**
     * Sin secreto configurado el comportamiento previo se mantiene.
     */
    @Test
    @DisplayName("Sin secreto configurado el borde sigue funcionando")
    public void doFilter_sinSecretoConfigurado_mantieneElComportamiento() throws Exception {
        // GIVEN
        givenAdminHeaders();

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "Sin secreto no debe rechazarse la identidad");
        assertEquals(Set.of("ROLE_ADMIN"), authorities(authentication));
    }

    /**
     * Los scopes se validan igual que los roles, contra una lista.
     */
    @Test
    @DisplayName("Un scope no reconocido se descarta")
    public void doFilter_conScopeNoReconocido_loDescarta() throws Exception {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "service");
        request.addHeader(GatewayAuthenticationFilter.HEADER_SERVICE_ID, "challenge-service");
        request.addHeader(GatewayAuthenticationFilter.HEADER_SERVICE_SCOPES,
                "READ_PARAMS,WRITE_EVERYTHING");

        // WHEN
        filter.doFilter(request, response, new MockFilterChain());

        // THEN
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertNotNull(authentication, "El microservicio debio autenticarse");
        assertEquals(Set.of("ROLE_MS", "SCOPE_READ_PARAMS"), authorities(authentication),
                "Solo deben sobrevivir los scopes de la lista permitida");
    }

    private Set<String> authorities(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
