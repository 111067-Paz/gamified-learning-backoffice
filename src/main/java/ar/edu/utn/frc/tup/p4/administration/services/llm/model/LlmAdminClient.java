package ar.edu.utn.frc.tup.p4.administration.services.llm.model;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound client to the LLM service (T07) admin endpoints, /api/llm/admin/*.
 * Frozen contract: S5 owns it and the other LLM slices mock it.
 */
public interface LlmAdminClient {

    /**
     * Lists the deployed evaluator models.
     *
     * @return the model list, never null.
     */
    List<LlmModelDto> listEvaluatorModels();

    /**
     * Returns the evaluator model currently active, if any.
     *
     * @return the active model.
     */
    Optional<LlmModelDto> findActiveModel();

    /**
     * Activates an evaluator model.
     *
     * @param modelId the model id.
     * @return the activated model.
     */
    LlmModelDto activateModel(UUID modelId);

    /**
     * Deletes an evaluator model.
     *
     * @param modelId the model id.
     */
    void deleteModel(UUID modelId);

    /**
     * Deploys a new evaluator model using a provider credential.
     *
     * @param request the deployment request.
     * @return the deployed model.
     */
    LlmModelDto deployModel(DeployModelRequestDto request);
}
