package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl;

import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;

/**
 * Implementation of {@link LlmCalibrationService} that delegates to the LLM
 * service client. It has no rules of its own: the profile belongs to T07.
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
}
