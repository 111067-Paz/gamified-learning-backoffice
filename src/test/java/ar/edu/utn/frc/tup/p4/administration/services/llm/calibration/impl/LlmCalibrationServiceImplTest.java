package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.calibration.LlmCalibrationException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * The service has no rules of its own: the calibration profile belongs to T07,
 * so it only hands the client's answer on, errors included.
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@DisplayName("LlmCalibrationServiceImpl")
class LlmCalibrationServiceImplTest {

    @Mock
    private LlmCalibrationClient client;

    @InjectMocks
    private LlmCalibrationServiceImpl service;

    @Test
    @DisplayName("The profile of T07 is returned untouched")
    void getInstitutionalProfile_clientAnswers_returnsTheSameProfile() {
        // GIVEN
        Map<String, Object> profile = Map.of("goldenSetVersionId", "g-1");
        when(client.findInstitutionalProfile()).thenReturn(Optional.of(profile));

        // WHEN
        Optional<Map<String, Object>> found = service.getInstitutionalProfile();

        // THEN
        assertTrue(found.isPresent());
        assertSame(profile, found.get());
    }

    @Test
    @DisplayName("No profile in T07 is an empty answer, not an error")
    void getInstitutionalProfile_noProfile_returnsEmpty() {
        // GIVEN
        when(client.findInstitutionalProfile()).thenReturn(Optional.empty());

        // WHEN
        Optional<Map<String, Object>> found = service.getInstitutionalProfile();

        // THEN
        assertTrue(found.isEmpty());
    }

    @Test
    @DisplayName("A failure of T07 reaches the caller with its own status")
    void getInstitutionalProfile_clientFails_propagatesTheException() {
        // GIVEN
        when(client.findInstitutionalProfile())
                .thenThrow(new LlmCalibrationException(HttpStatus.SERVICE_UNAVAILABLE, "T07 is down"));

        // WHEN
        Executable reading = service::getInstitutionalProfile;

        // THEN
        LlmCalibrationException exception = assertThrows(LlmCalibrationException.class, reading);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
    }
}
