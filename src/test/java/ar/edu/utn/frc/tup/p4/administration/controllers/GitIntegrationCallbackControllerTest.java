package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP mapping of the public GitHub callback.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for GitIntegrationCallbackController")
class GitIntegrationCallbackControllerTest {

    /** Callback path. */
    private static final String CALLBACK = "/api/backoffice/public/git-integrations/github/callback";

    /** Mocked use case port. */
    @Mock
    private GitIntegrationService service;

    /** Settings of the test. */
    private GitIntegrationProperties properties;

    /** MockMvc over the controller alone. */
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        properties = new GitIntegrationProperties();
        mockMvc = MockMvcBuilders.standaloneSetup(new GitIntegrationCallbackController(service, properties))
                .setControllerAdvice(new GlobalExceptionHandler())
                .addPlaceholderValue("app.api.public-path", "/api/backoffice/public")
                .build();
    }

    @Test
    @DisplayName("A valid callback redirects to the frontend with a safe result and without the state")
    void callback_valid_redirectsWithoutState() throws Exception {
        properties.setFrontendReturnUrl("https://backoffice.example/admin/git-integration");

        mockMvc.perform(get(CALLBACK).param("installation_id", "12345678").param("setup_action", "install")
                        .param("state", "plain-state"))
                .andExpect(status().isFound())
                .andExpect(header().string("Location",
                        "https://backoffice.example/admin/git-integration?result=success"));
        verify(service).completeInstallation("12345678", "plain-state");
    }

    @Test
    @DisplayName("A valid callback without a configured return URL answers 200")
    void callback_validWithoutReturnUrl_returns200() throws Exception {
        mockMvc.perform(get(CALLBACK).param("installation_id", "1").param("state", "s"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("The callback answers 400 when installation_id or state are missing")
    void callback_missingParameters_returns400() throws Exception {
        mockMvc.perform(get(CALLBACK).param("state", "s")).andExpect(status().isBadRequest());
        mockMvc.perform(get(CALLBACK).param("installation_id", "1")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("The callback answers 400 when installation_id is not numeric")
    void callback_nonNumericInstallationId_returns400() throws Exception {
        doThrow(new BackofficeException(HttpStatus.BAD_REQUEST, "installation_id must be a positive number"))
                .when(service).completeInstallation("abc", "s");

        mockMvc.perform(get(CALLBACK).param("installation_id", "abc").param("state", "s"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("The callback answers 409 for an invalid, expired or used state")
    void callback_invalidState_returns409() throws Exception {
        doThrow(new BusinessConflictException("invalid state"))
                .when(service).completeInstallation("1", "forged");

        mockMvc.perform(get(CALLBACK).param("installation_id", "1").param("state", "forged"))
                .andExpect(status().isConflict());
    }
}
