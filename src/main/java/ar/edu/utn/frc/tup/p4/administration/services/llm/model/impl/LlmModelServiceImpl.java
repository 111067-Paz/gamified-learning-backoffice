package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model.LlmModelException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmModelService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of {@link LlmModelService} that orchestrates the ADMIN model
 * screen delegating to the LLM service client.
 */
@Service
@RequiredArgsConstructor
public class LlmModelServiceImpl implements LlmModelService {

    /** Outbound client to the LLM service admin endpoints. */
    private final LlmAdminClient client;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<LlmModelDto> getModels() {
        List<LlmModelDto> models = client.listEvaluatorModels();
        if (models == null) {
            return List.of();
        }
        return models;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<LlmModelDto> getActiveModel() {
        return client.findActiveModel();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto activateModel(UUID modelId) {
        if (modelId == null) {
            throw new LlmModelException(HttpStatus.BAD_REQUEST, "modelId cannot be null");
        }
        return client.activateModel(modelId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteModel(UUID modelId) {
        if (modelId == null) {
            throw new LlmModelException(HttpStatus.BAD_REQUEST, "modelId cannot be null");
        }
        client.deleteModel(modelId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto deployModel(DeployModelRequestDto request) {
        if (request == null) {
            throw new LlmModelException(HttpStatus.BAD_REQUEST, "Deployment request body cannot be null");
        }
        if (request.getCredentialId() == null) {
            throw new LlmModelException(HttpStatus.BAD_REQUEST, "credentialId cannot be null");
        }
        if (request.getModelName() == null || request.getModelName().isBlank()) {
            throw new LlmModelException(HttpStatus.BAD_REQUEST, "modelName cannot be blank");
        }
        if (request.getModelVersion() == null || request.getModelVersion().isBlank()) {
            throw new LlmModelException(HttpStatus.BAD_REQUEST, "modelVersion cannot be blank");
        }
        return client.deployModel(request);
    }
}
