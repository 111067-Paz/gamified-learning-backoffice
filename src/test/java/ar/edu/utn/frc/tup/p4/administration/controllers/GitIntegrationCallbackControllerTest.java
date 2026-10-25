package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.exceptions.GitInstallationVerificationException;
import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * HTTP mapping of the public GitHub callback: the browser always gets a redirect
 * with a safe result code, and no sensitive value comes back in the URL.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for GitIntegrationCallbackController")
class GitIntegrationCallbackControllerTest {

    /** Callback path. */
    private static final String CALLBACK = "/api/backoffice/public/git-integrations/github/callback";

    /** Frontend result page. */
    private static final String RETURN_URL = "https://backoffice.example/admin/git-integration";

    /** Plain state of the tests; it must never appear in a response. */
    private static final String STATE = "plain-state-value";

    /** Installation id of the tests; it must never appear in a response. */
    private static final String INSTALLATION_ID = "12345678";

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
        properties.setFrontendReturnUrl(RETURN_URL);
        mockMvc = MockMvcBuilders.standaloneSetup(new GitIntegrationCallbackController(service, properties))
                .setControllerAdvice(new GlobalExceptionHandler(), new GitInstallationVerificationExceptionHandler(Clock.systemUTC()))
                .addPlaceholderValue("app.api.public-path", "/api/backoffice/public")
                .build();
    }

    private void assertRedirectsWith(MvcResult result, String code) {
        String location = result.getResponse().getHeader("Location");
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
        assertEquals(RETURN_URL + "?result=" + code, location);
        assertFalse(location.contains(STATE), "The state must not travel back");
        assertFalse(location.contains(INSTALLATION_ID), "The installation id must not travel back");
    }

    @Test
    @DisplayName("A valid callback redirects with installation_completed")
    void callback_valid_redirectsCompleted() throws Exception {
        // GIVEN
        // A callback with installation_id, setup_action and state

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("setup_action", "install").param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "installation_completed");
        verify(service).completeInstallation(INSTALLATION_ID, STATE);
    }

    @Test
    @DisplayName("An invalid, expired or used state redirects with invalid_or_expired_state, not a JSON 409")
    void callback_invalidState_redirectsInvalidOrExpired() throws Exception {
        // GIVEN
        doThrow(new BusinessConflictException("invalid state"))
                .when(service).completeInstallation(INSTALLATION_ID, STATE);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "invalid_or_expired_state");
    }

    @Test
    @DisplayName("A storage failure redirects with installation_failed and no detail")
    void callback_storageFailure_redirectsFailed() throws Exception {
        // GIVEN
        doThrow(new DataIntegrityViolationException("could not execute statement; state=" + STATE))
                .when(service).completeInstallation(INSTALLATION_ID, STATE);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "installation_failed");
    }

    @Test
    @DisplayName("GitHub coming back without an installation calls cancel and redirects with installation_cancelled")
    void callback_withoutInstallationId_callsCancelAndRedirectsCancelled() throws Exception {
        // GIVEN
        // A callback that carries only the state

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "installation_cancelled");
        verify(service).cancelInstallation(STATE);
    }

    @Test
    @DisplayName("GitHub coming back without an installation with invalid state redirects with invalid_or_expired_state")
    void callback_withoutInstallationIdInvalidState_redirectsInvalidOrExpired() throws Exception {
        // GIVEN
        doThrow(new BusinessConflictException("invalid state"))
                .when(service).cancelInstallation(STATE);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "invalid_or_expired_state");
        verify(service).cancelInstallation(STATE);
    }

    @Test
    @DisplayName("A cancellation storage failure redirects with installation_failed and no detail")
    void callback_cancellationStorageFailure_redirectsFailed() throws Exception {
        // GIVEN
        doThrow(new DataIntegrityViolationException("could not execute statement; state=" + STATE))
                .when(service).cancelInstallation(STATE);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "installation_failed");
        verify(service).cancelInstallation(STATE);
    }

    @Test
    @DisplayName("A callback without state is malformed and answers 400")
    void callback_withoutState_returns400() throws Exception {
        // GIVEN
        // A callback that carries only the installation id

        // WHEN
        mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID))
                .andExpect(status().isBadRequest());

        // THEN
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("A non-numeric installation_id answers 400 with the stable code")
    void callback_nonNumericInstallationId_returns400() throws Exception {
        // GIVEN
        properties.setFrontendReturnUrl("");
        doThrow(new GitInstallationVerificationException(HttpStatus.BAD_REQUEST, "installation_id_invalid",
                "installation_id must be a positive number", false))
                .when(service).completeInstallation("abc", STATE);

        // WHEN / THEN
        mockMvc.perform(get(CALLBACK).param("installation_id", "abc").param("state", STATE))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("installation_id_invalid"));
    }

    @Test
    @DisplayName("A verification failure redirects with installation_failed and no detail")
    void callback_verificationFailure_redirectsFailed() throws Exception {
        // GIVEN
        doThrow(new GitInstallationVerificationException(HttpStatus.UNPROCESSABLE_ENTITY,
                "installation_not_found_for_app", "No installation was found.", false))
                .when(service).completeInstallation(INSTALLATION_ID, STATE);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "installation_failed");
    }

    @Test
    @DisplayName("Without a return URL a valid callback answers 200")
    void callback_validWithoutReturnUrl_returns200() throws Exception {
        // GIVEN
        properties.setFrontendReturnUrl("");

        // WHEN / THEN
        mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID).param("state", STATE))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    @DisplayName("Without a return URL there is no safe redirect: invalid state answers 409")
    void callback_invalidStateWithoutReturnUrl_returns409() throws Exception {
        // GIVEN
        properties.setFrontendReturnUrl(" ");
        doThrow(new BusinessConflictException("invalid state"))
                .when(service).completeInstallation(INSTALLATION_ID, STATE);

        // WHEN / THEN
        mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID).param("state", STATE))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Without a return URL a callback without installation_id cancels and answers 204")
    void callback_withoutInstallationIdAndReturnUrl_cancelsAndReturns204() throws Exception {
        // GIVEN
        properties.setFrontendReturnUrl("");

        // WHEN
        mockMvc.perform(get(CALLBACK).param("state", STATE))
                .andExpect(status().isNoContent())
                .andExpect(header().doesNotExist("Location"));

        // THEN
        verify(service).cancelInstallation(STATE);
    }
}
