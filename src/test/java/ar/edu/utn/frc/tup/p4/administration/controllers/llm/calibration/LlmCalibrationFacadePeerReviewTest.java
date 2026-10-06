package ar.edu.utn.frc.tup.p4.administration.controllers.llm.calibration;

import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.calibration.LlmCalibrationException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationService;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl.DefaultLlmCalibrationClient;
import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Peer review automated verification for HU06 Institutional Calibration Facade (06-T7 #4544).
 * Validates contract compliance, Option A facade behavior, 204 No Content semantics,
 * and fallback exceptions when T07 is unconfigured or unavailable.
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@DisplayName("LlmCalibrationFacadePeerReviewTest (06-T7 #4544)")
class LlmCalibrationFacadePeerReviewTest {

    private static final String PROFILE_URL = "/api/backoffice/llm/golden-set/profile";

    @Mock
    private LlmCalibrationService calibrationService;

    @InjectMocks
    private LlmCalibrationProfileController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("Peer Review Criteria 1: 200 OK returns exact JSON payload preserving dynamic fields")
    void getProfile_profilePresent_returns200WithFullPayload() throws Exception {
        // GIVEN
        Map<String, Object> payload = Map.of(
                "goldenSetVersionId", "9b1e2c3a-0000-4000-8000-000000000020",
                "rubricVersionId", "9b1e2c3a-0000-4000-8000-000000000010",
                "configuredAt", "2026-10-04T12:00:00Z",
                "extraField", "preserved"
        );
        when(calibrationService.getInstitutionalProfile()).thenReturn(Optional.of(payload));

        // WHEN / THEN
        mockMvc.perform(get(PROFILE_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goldenSetVersionId").value("9b1e2c3a-0000-4000-8000-000000000020"))
                .andExpect(jsonPath("$.rubricVersionId").value("9b1e2c3a-0000-4000-8000-000000000010"))
                .andExpect(jsonPath("$.configuredAt").value("2026-10-04T12:00:00Z"))
                .andExpect(jsonPath("$.extraField").value("preserved"));
        verify(calibrationService).getInstitutionalProfile();
    }

    @Test
    @DisplayName("Peer Review Criteria 2: Absence of profile in T07 maps to 204 No Content without body")
    void getProfile_emptyProfile_returns204NoContent() throws Exception {
        // GIVEN
        when(calibrationService.getInstitutionalProfile()).thenReturn(Optional.empty());

        // WHEN / THEN
        mockMvc.perform(get(PROFILE_URL))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(calibrationService).getInstitutionalProfile();
    }

    @Test
    @DisplayName("Peer Review Criteria 3: T07 fallback client fails fast with 503 SERVICE_UNAVAILABLE")
    void fallbackClient_findInstitutionalProfile_throws503ServiceUnavailable() {
        // GIVEN
        DefaultLlmCalibrationClient fallbackClient = new DefaultLlmCalibrationClient();

        // WHEN
        LlmCalibrationException thrown = assertThrows(LlmCalibrationException.class,
                fallbackClient::findInstitutionalProfile);

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, thrown.getStatusCode());
        assertEquals("The LLM service (T07) client is not configured; the calibration profile cannot be read",
                thrown.getReason());
    }
}
