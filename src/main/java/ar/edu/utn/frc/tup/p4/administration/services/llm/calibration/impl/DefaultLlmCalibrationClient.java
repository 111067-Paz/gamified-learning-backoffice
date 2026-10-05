package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl;

import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.calibration.LlmCalibrationException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationClient;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Optional;

/**
 * Default fallback implementation of {@link LlmCalibrationClient}, registered only
 * while no M2M client to T07 exists. Unlike the model client, its read does not
 * answer empty: an empty answer would claim that T07 has no profile, when the
 * truth is that nobody asked T07. It fails with 503 so the screen says so.
 */
@Slf4j
@NoArgsConstructor
public class DefaultLlmCalibrationClient implements LlmCalibrationClient {

    /** Actionable message returned when the fallback client is reached. */
    static final String NOT_CONFIGURED_MESSAGE =
            "The LLM service (T07) client is not configured; the calibration profile cannot be read";

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Map<String, Object>> findInstitutionalProfile() {
        log.warn("findInstitutionalProfile rejected: no LLM service client configured");
        throw new LlmCalibrationException(HttpStatus.SERVICE_UNAVAILABLE, NOT_CONFIGURED_MESSAGE);
    }
}
