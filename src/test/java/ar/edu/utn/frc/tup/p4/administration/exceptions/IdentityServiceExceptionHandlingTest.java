package ar.edu.utn.frc.tup.p4.administration.exceptions;

import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies that IdentityServiceException really reaches the client as an
 * ErrorApi. The exception extends ResponseStatusException on purpose, so
 * the existing GlobalExceptionHandler translates it without needing a
 * dedicated handler. This test exercises the real Spring exception
 * resolution path instead of asserting the exception in isolation.
 */
public class IdentityServiceExceptionHandlingTest {

    private static final String BUSINESS_MESSAGE =
            "La plataforma no puede quedar con cero administradores activos";

    private MockMvc mockMvc;

    /**
     * Minimal controller that fails the way the T01 client would.
     */
    @RestController
    static class FailingController {

        @GetMapping("/test/identity")
        public String failLikeT01() {
            throw new IdentityServiceException(HttpStatus.CONFLICT, BUSINESS_MESSAGE,
                    new IllegalStateException("detalle interno del upstream"));
        }
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    /**
     * El mensaje de negocio de T01 llega intacto dentro del ErrorApi.
     */
    @Test
    @DisplayName("IdentityServiceException se traduce a ErrorApi conservando el mensaje")
    public void identityServiceException_alPropagarse_seTraduceAErrorApi() throws Exception {
        // GIVEN / WHEN
        mockMvc.perform(get("/test/identity"))
                // THEN
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(HttpStatus.CONFLICT.value()))
                .andExpect(jsonPath("$.error").value(HttpStatus.CONFLICT.getReasonPhrase()))
                .andExpect(jsonPath("$.message").value(BUSINESS_MESSAGE))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    /**
     * El detalle interno del upstream nunca se filtra al cliente.
     */
    @Test
    @DisplayName("El detalle interno del upstream no se expone")
    public void identityServiceException_alPropagarse_noFiltraElDetalleInterno() throws Exception {
        // GIVEN / WHEN / THEN
        mockMvc.perform(get("/test/identity"))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.not(
                                org.hamcrest.Matchers.containsString("detalle interno"))));
    }
}
