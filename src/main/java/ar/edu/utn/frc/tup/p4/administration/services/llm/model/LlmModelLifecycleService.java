package ar.edu.utn.frc.tup.p4.administration.services.llm.model;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.ModelActivationResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.LlmFunction;

import java.util.Optional;
import java.util.UUID;

/**
 * Lifecycle port of the LLM models (implemented by S5, frozen contract).
 * Consumers: S6 (review verdicts and drift fallback) and S4 (active model for
 * T07).
 */
public interface LlmModelLifecycleService {

    /**
     * Gets a model. Throws ResourceNotFoundException when it does not exist.
     * @param modelId model identifier
     * @return the current state of the model
     */
    LlmModelResponseDto getModel(UUID modelId);

    /**
     * Applies the verdict of a golden set review: PENDING_REVIEW or REJECTED
     * becomes APPROVED when the error is within tolerance, REJECTED otherwise.
     * @param modelId model identifier
     * @param withinTolerance true when the review is within the PAR-14
     *   tolerance
     * @return the model after the transition
     */
    LlmModelResponseDto markReviewResult(UUID modelId, boolean withinTolerance);

    /**
     * Finds the active model of a function.
     * @param function platform function
     * @return the ACTIVE model, or empty when the function has none
     */
    Optional<LlmModelResponseDto> findActive(LlmFunction function);

    /**
     * Replaces the active model of a function with its most recent RESERVE or
     * APPROVED model, marks the drifted model as REJECTED and emits
     * MODEL_PROVIDER_CHANGED.
     * @param function platform function
     * @param reason reason of the switch, e.g. DRIFT_FALLBACK
     * @return the result of the switch
     */
    ModelActivationResponseDto switchToFallback(LlmFunction function, String reason);
}
