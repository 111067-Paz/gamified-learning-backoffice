package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.calibration.LlmCalibrationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The fallback client answers while no M2M client to T07 exists. It never
 * claims there is no profile, because that would be a fake answer: it says T07
 * is not available, so the screen can show exactly that.
 */
@Tag("unit")
@DisplayName("DefaultLlmCalibrationClient")
class DefaultLlmCalibrationClientTest {

    private final DefaultLlmCalibrationClient client = new DefaultLlmCalibrationClient();

    @Test
    @DisplayName("Reading the profile fails with 503: an empty answer would claim there is none")
    void findInstitutionalProfile_noClientConfigured_throws503() {
        // GIVEN the fallback client

        // WHEN
        LlmCalibrationException exception = assertThrows(LlmCalibrationException.class,
                client::findInstitutionalProfile);

        // THEN
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
        assertEquals(DefaultLlmCalibrationClient.NOT_CONFIGURED_MESSAGE, exception.getReason());
    }
}
