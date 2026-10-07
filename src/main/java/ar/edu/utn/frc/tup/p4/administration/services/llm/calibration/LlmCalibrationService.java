package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Use cases of the ADMIN calibration screens: the institutional profile and
 * the calibration runs. The Backoffice is a facade: the golden set, the
 * rubric, the runs and the error calculation belong to T07.
 */
public interface LlmCalibrationService {

    /**
     * Returns the institutional calibration profile as T07 reports it.
     *
     * @return the profile, or empty when T07 has none configured.
     */
    Optional<Map<String, Object>> getInstitutionalProfile();

    /**
     * Returns the institutional calibration runs as T07 reports them, without
     * sorting or filtering.
     *
     * @return the runs; empty when T07 has none.
     */
    List<Map<String, Object>> getRuns();

    /**
     * Asks T07 to start an institutional calibration run.
     *
     * @param idempotencyKey the Idempotency-Key of the ADMIN request, or null
     *                       when it sent none.
     * @return the answer of T07 as it sent it; empty when it sent no body.
     */
    Map<String, Object> startRun(String idempotencyKey);

    /**
     * Returns one institutional calibration run as T07 reports it.
     *
     * @param runId the run id in T07.
     * @return the run with its errors by dimension.
     */
    Map<String, Object> getRun(UUID runId);
}
