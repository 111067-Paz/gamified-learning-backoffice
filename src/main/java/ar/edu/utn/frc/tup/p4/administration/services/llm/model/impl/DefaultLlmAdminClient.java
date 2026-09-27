package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Default fallback implementation of {@link LlmAdminClient}.
 * Safe in-memory defaults; backs off when an M2M client to T07 is registered.
 */
@Slf4j
@NoArgsConstructor
public class DefaultLlmAdminClient implements LlmAdminClient {

    /** Fallback temperature used by the deployed model stub. */
    private static final BigDecimal FALLBACK_TEMPERATURE = new BigDecimal("0.20");

    /** Fallback maximum tokens used by the deployed model stub. */
    private static final int FALLBACK_MAX_TOKENS = 800;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<LlmModelDto> listEvaluatorModels() {
        return List.of();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<LlmModelDto> findActiveModel() {
        return Optional.empty();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto activateModel(UUID modelId) {
        log.debug("activateModel called for id: {}", modelId);
        return LlmModelDto.builder()
                .id(modelId)
                .status(LlmModelStatus.ACTIVE)
                .build();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteModel(UUID modelId) {
        log.debug("deleteModel called for id: {}", modelId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto deployModel(DeployModelRequestDto request) {
        String modelName = request != null && request.getModelName() != null
                ? request.getModelName()
                : "unknown";
        LlmFunction function = request != null && request.getFunction() != null
                ? request.getFunction()
                : LlmFunction.EVALUATOR;
        return LlmModelDto.builder()
                .id(UUID.randomUUID())
                .modelName(modelName)
                .function(function)
                .status(LlmModelStatus.PENDING_REVIEW)
                .temperature(FALLBACK_TEMPERATURE)
                .maxTokens(FALLBACK_MAX_TOKENS)
                .build();
    }
}
