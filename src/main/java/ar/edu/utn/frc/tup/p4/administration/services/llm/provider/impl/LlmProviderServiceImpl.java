package ar.edu.utn.frc.tup.p4.administration.services.llm.provider.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.provider.LlmProviderException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Implementation of {@link LlmProviderService} that orchestrates credential
 * management and validation while communicating with the upstream LLM service client.
 */
@Service
@RequiredArgsConstructor
public class LlmProviderServiceImpl implements LlmProviderService {

    /**
     * Outbound client to the upstream LLM service.
     */
    private final LlmProviderClient client;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderSummaryDto> getProviders() {
        List<ProviderSummaryDto> providers = client.listInstalledProviders();
        if (providers == null) {
            return List.of();
        }
        return providers;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderCredentialSummaryDto> getCredentials() {
        List<ProviderCredentialSummaryDto> credentials = client.listProviderCredentials();
        if (credentials == null) {
            return List.of();
        }
        return credentials;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProviderCredentialSummaryDto createCredential(CreateProviderCredentialRequestDto request) {
        if (request == null) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "Credential request body cannot be null");
        }
        if (request.getProviderKey() == null || request.getProviderKey().isBlank()) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "providerKey cannot be blank");
        }
        if (request.getDisplayName() == null || request.getDisplayName().isBlank()) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "displayName cannot be blank");
        }

        return client.createProviderCredential(request);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void disableCredential(UUID credentialId) {
        if (credentialId == null) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "credentialId cannot be null");
        }
        client.disableProviderCredential(credentialId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<DiscoveredModelDto> discoverModels(UUID credentialId) {
        if (credentialId == null) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "credentialId cannot be null");
        }
        List<DiscoveredModelDto> models = client.discoverProviderModels(credentialId);
        if (models == null) {
            return List.of();
        }
        return models;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TestModelResponseDto testModel(UUID credentialId, TestModelRequestDto request) {
        if (credentialId == null) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "credentialId cannot be null");
        }
        if (request == null || request.getModelId() == null || request.getModelId().isBlank()) {
            throw new LlmProviderException(HttpStatus.BAD_REQUEST, "modelId cannot be blank");
        }
        return client.testProviderModel(credentialId, request);
    }
}
