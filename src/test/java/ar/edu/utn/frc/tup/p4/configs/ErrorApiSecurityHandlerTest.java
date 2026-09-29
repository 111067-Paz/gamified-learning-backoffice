package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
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
@Tag("unit")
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
     * A request without a valid identity answers 401 with ErrorApi.
     */
    @Test
    @DisplayName("commence answers 401 with the ErrorApi DTO")
    public void commence_withoutValidIdentity_returnsErrorApiWith401() throws Exception {
        // GIVEN
        InsufficientAuthenticationException cause =
                new InsufficientAuthenticationException("no gateway headers");

        // WHEN
        securityHandler.commence(request, response, cause);

        // THEN
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        ErrorApi body = objectMapper.readValue(response.getContentAsString(), ErrorApi.class);
        assertEquals(401, body.getStatus());
        assertEquals("Unauthorized", body.getError());
        assertEquals("Missing or invalid credentials", body.getMessage());
        assertNotNull(body.getTimestamp());
    }

    /**
     * An identity without enough permissions answers 403 with ErrorApi.
     */
    @Test
    @DisplayName("handle answers 403 with the ErrorApi DTO")
    public void handle_withoutEnoughPermissions_returnsErrorApiWith403() throws Exception {
        // GIVEN
        AccessDeniedException cause = new AccessDeniedException("insufficient role");

        // WHEN
        securityHandler.handle(request, response, cause);

        // THEN
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentType().startsWith(MediaType.APPLICATION_JSON_VALUE));
        ErrorApi body = objectMapper.readValue(response.getContentAsString(), ErrorApi.class);
        assertEquals(403, body.getStatus());
        assertEquals("Forbidden", body.getError());
        assertEquals("Access denied: insufficient permissions", body.getMessage());
        assertNotNull(body.getTimestamp());
    }
}
