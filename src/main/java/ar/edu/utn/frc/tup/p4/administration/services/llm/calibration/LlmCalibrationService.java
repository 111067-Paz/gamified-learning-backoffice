package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration;

import java.util.Map;
import java.util.Optional;

/**
 * Use case of the ADMIN calibration screen. The Backoffice is a facade: the
 * golden set, the rubric and the error calculation belong to T07.
 */
public interface LlmCalibrationService {

    /**
     * Returns the institutional calibration profile as T07 reports it.
     *
     * @return the profile, or empty when T07 has none configured.
     */
    Optional<Map<String, Object>> getInstitutionalProfile();
}
