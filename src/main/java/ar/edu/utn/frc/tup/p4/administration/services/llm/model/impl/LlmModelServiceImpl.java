package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmModelService;
import ar.edu.utn.frc.tup.p4.common.dtos.PageDto;
import ar.edu.utn.frc.tup.p4.common.dtos.PageQueryDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of {@link LlmModelService} that orchestrates the ADMIN model
 * screen delegating to the LLM service client. Input is validated once, at the
 * HTTP edge, by Bean Validation on {@link DeployModelRequestDto}; lifecycle rules
 * belong to T07.
 */
@Service
@RequiredArgsConstructor
public class LlmModelServiceImpl implements LlmModelService {

    /** Page size of the model list when the caller sends none. */
    private static final int DEFAULT_PAGE_SIZE = 10;

    /** Outbound client to the LLM service admin endpoints. */
    private final LlmAdminClient client;

    /**
     * {@inheritDoc}
     */
    @Override
    public PageDto<LlmModelDto> getModels(PageQueryDto query) {
        List<LlmModelDto> models = client.listEvaluatorModels();
        return PageDto.of(models, query.resolvedPage(), query.resolvedSize(DEFAULT_PAGE_SIZE));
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
        return client.activateModel(modelId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteModel(UUID modelId) {
        client.deleteModel(modelId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto deployModel(DeployModelRequestDto request) {
        return client.deployModel(request);
    }
}
