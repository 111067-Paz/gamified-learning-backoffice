package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for ErrorApiSecurityHandler (US-03 T1).
 */
public class ErrorApiSecurityHandlerTest {

    private ObjectMapper objectMapper;
    private ErrorApiSecurityHandler securityHandler;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        securityHandler = new ErrorApiSecurityHandler(objectMapper);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    /**
     * Una peticion sin identidad valida responde 401 con ErrorApi.
     */
    @Test
    @DisplayName("commence responde 401 con el DTO ErrorApi de catedra")
    public void commence_sinIdentidadValida_respondeErrorApiConEstado401() throws Exception {
        // GIVEN
        InsufficientAuthenticationException cause =
                new InsufficientAuthenticationException("sin headers del gateway");

        // WHEN
        securityHandler.commence(request, response, cause);

        // THEN
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        ErrorApi body = objectMapper.readValue(response.getContentAsString(), ErrorApi.class);
        assertEquals(401, body.getStatus());
        assertEquals("Unauthorized", body.getError());
        assertEquals("Credenciales ausentes o invalidas", body.getMessage());
        assertNotNull(body.getTimestamp());
    }

    /**
     * Una identidad sin permisos suficientes responde 403 con ErrorApi.
     */
    @Test
    @DisplayName("handle responde 403 con el DTO ErrorApi de catedra")
    public void handle_sinPermisosSuficientes_respondeErrorApiConEstado403() throws Exception {
        // GIVEN
        AccessDeniedException cause = new AccessDeniedException("rol insuficiente");

        // WHEN
        securityHandler.handle(request, response, cause);

        // THEN
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        ErrorApi body = objectMapper.readValue(response.getContentAsString(), ErrorApi.class);
        assertEquals(403, body.getStatus());
        assertEquals("Forbidden", body.getError());
        assertEquals("Acceso denegado o permisos insuficientes", body.getMessage());
        assertNotNull(body.getTimestamp());
    }
}
