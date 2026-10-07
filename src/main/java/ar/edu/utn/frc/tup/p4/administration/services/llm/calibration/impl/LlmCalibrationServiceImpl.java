package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl;

import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of {@link LlmCalibrationService} that delegates to the LLM
 * service client. It has no rules of its own: the profile and the runs belong
 * to T07.
 */
@Service
@RequiredArgsConstructor
public class LlmCalibrationServiceImpl implements LlmCalibrationService {

    /** Outbound client to the institutional calibration endpoints of T07. */
    private final LlmCalibrationClient client;

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Map<String, Object>> getInstitutionalProfile() {
        return client.findInstitutionalProfile();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Map<String, Object>> getRuns() {
        return client.findRuns();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, Object> startRun(String idempotencyKey) {
        return client.startRun(idempotencyKey);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, Object> getRun(UUID runId) {
        return client.findRun(runId);
    }
}
