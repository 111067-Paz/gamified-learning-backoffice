package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.exceptions.GitInstallationVerificationException;
import ar.edu.utn.frc.tup.p4.administration.services.GitIntegrationService;
import ar.edu.utn.frc.tup.p4.administration.services.impl.GitInstallationFlowService;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import ar.edu.utn.frc.tup.p4.configs.GitIntegrationProperties;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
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
import static org.mockito.Mockito.when;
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

    /** Course callback that receives the states owned by the other service. */
    private static final String COURSE_CALLBACK_URL = "https://course.example/api/course/public"
            + "/course-cohorts/git/installations/github/callback";

    /** Plain state of the tests; it must never appear in a response. */
    private static final String STATE = "plain-state-value";

    /** Installation id of the tests; it must never appear in a response. */
    private static final String INSTALLATION_ID = "12345678";

    /** Setup action reported by GitHub. */
    private static final String SETUP_ACTION = "install";

    /** Mocked use case port. */
    @Mock
    private GitIntegrationService service;

    /** Mocked owner of the installation state. */
    @Mock
    private GitInstallationFlowService flowService;

    /** Settings of the test. */
    private GitIntegrationProperties properties;

    /** MockMvc over the controller alone. */
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        properties = new GitIntegrationProperties();
        properties.setFrontendReturnUrl(RETURN_URL);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new GitIntegrationCallbackController(service, flowService, properties))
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

    private void assertRedirectsToCourse(MvcResult result, String query) {
        String location = result.getResponse().getHeader("Location");
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
        assertEquals(COURSE_CALLBACK_URL + query, location);
        assertFalse(location.startsWith(RETURN_URL), "The course state must not fall back to the frontend");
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
    @DisplayName("A state owned by this service keeps the frontend redirect even with a course callback configured")
    void callback_ownStateWithCourseUrl_keepsFrontendRedirect() throws Exception {
        // GIVEN
        when(flowService.belongsToThisService(STATE)).thenReturn(true);
        properties.setCourseCallbackUrl(COURSE_CALLBACK_URL);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("setup_action", SETUP_ACTION).param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "installation_completed");
        verify(flowService).belongsToThisService(STATE);
        verify(service).completeInstallation(INSTALLATION_ID, STATE);
    }

    @Test
    @DisplayName("A foreign state with every callback parameter is forwarded to the course callback")
    void callback_foreignStateWithAllParams_redirectsToCourse() throws Exception {
        // GIVEN
        when(flowService.belongsToThisService(STATE)).thenReturn(false);
        properties.setCourseCallbackUrl(COURSE_CALLBACK_URL);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("setup_action", SETUP_ACTION).param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsToCourse(result, "?state=" + STATE + "&installation_id=" + INSTALLATION_ID
                + "&setup_action=" + SETUP_ACTION);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("A foreign cancellation without installation_id is forwarded without inventing parameters")
    void callback_foreignCancellation_redirectsToCourseWithoutInstallationId() throws Exception {
        // GIVEN
        when(flowService.belongsToThisService(STATE)).thenReturn(false);
        properties.setCourseCallbackUrl(COURSE_CALLBACK_URL);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        String location = result.getResponse().getHeader("Location");
        assertRedirectsToCourse(result, "?state=" + STATE);
        assertFalse(location.contains("installation_id"), "A cancellation must not invent an installation id");
        assertFalse(location.contains("setup_action"), "A cancellation must not invent a setup action");
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("A foreign state is forwarded to the course callback before the frontend redirect")
    void callback_foreignState_evaluatesCourseBeforeFrontend() throws Exception {
        // GIVEN
        when(flowService.belongsToThisService(STATE)).thenReturn(false);
        properties.setCourseCallbackUrl(COURSE_CALLBACK_URL);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsToCourse(result, "?state=" + STATE + "&installation_id=" + INSTALLATION_ID);
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("A foreign state without a course callback URL keeps the legacy frontend behavior")
    void callback_foreignStateWithoutCourseUrl_keepsLegacyRedirect() throws Exception {
        // GIVEN
        when(flowService.belongsToThisService(STATE)).thenReturn(false);
        properties.setCourseCallbackUrl("");
        doThrow(new BusinessConflictException("invalid state"))
                .when(service).completeInstallation(INSTALLATION_ID, STATE);

        // WHEN
        MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                        .param("state", STATE))
                .andExpect(status().isFound())
                .andReturn();

        // THEN
        assertRedirectsWith(result, "invalid_or_expired_state");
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
    @DisplayName("A storage failure redirects with installation_failed and never exposes the state in the location or logs")
    void callback_storageFailure_redirectsFailedWithoutState() throws Exception {
        // GIVEN
        doThrow(new DataIntegrityViolationException("could not execute statement; state=" + STATE))
                .when(service).completeInstallation(INSTALLATION_ID, STATE);
        Logger controllerLogger = (Logger) LoggerFactory.getLogger(GitIntegrationCallbackController.class);
        Level previousLevel = controllerLogger.getLevel();
        controllerLogger.setLevel(Level.ALL);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        controllerLogger.addAppender(logs);

        try {
            // WHEN
            MvcResult result = mockMvc.perform(get(CALLBACK).param("installation_id", INSTALLATION_ID)
                            .param("state", STATE))
                    .andExpect(status().isFound())
                    .andReturn();

            // THEN
            assertRedirectsWith(result, "installation_failed");
            for (ILoggingEvent event : logs.list) {
                assertFalse(event.getFormattedMessage().contains(STATE), "The state must never be logged");
            }
        } finally {
            controllerLogger.detachAppender(logs);
            controllerLogger.setLevel(previousLevel);
        }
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
