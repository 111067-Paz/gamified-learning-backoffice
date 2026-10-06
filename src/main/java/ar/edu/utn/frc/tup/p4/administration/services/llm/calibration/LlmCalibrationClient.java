package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration;

import java.util.Map;
import java.util.Optional;

/**
 * Outbound client to the institutional calibration endpoints of T07
 * (/api/llm/admin/institutional-calibration/*). The Backoffice keeps and
 * computes nothing: it asks T07. Never returns a fake result: failures raise
 * {@code LlmCalibrationException} with 502 (T07 refused the service token or
 * answered something unreadable) or 503 (T07 unreachable or no client
 * configured).
 */
public interface LlmCalibrationClient {

    /**
     * Returns the institutional calibration profile (golden set and rubric).
     * T07 defines its schema as a free object, so it is returned as T07 sent it.
     *
     * @return the profile, or empty when T07 has none configured.
     */
    Optional<Map<String, Object>> findInstitutionalProfile();
}
