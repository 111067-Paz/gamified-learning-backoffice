package ar.edu.utn.frc.tup.p4.administration.services.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import java.util.List;
import java.util.UUID;

/**
 * Application service for managing LLM providers, credentials and model discovery.
 */
public interface LlmProviderService {

    /**
     * Retrieves all available LLM providers.
     *
     * @return list of provider summaries
     */
    List<ProviderSummaryDto> getProviders();

    /**
     * Retrieves all configured credentials without secret values.
     *
     * @return list of credential summaries
     */
    List<ProviderCredentialSummaryDto> getCredentials();

    /**
     * Registers a new provider credential.
     *
     * @param request configuration and secret material
     * @return summary of the created credential
     */
    ProviderCredentialSummaryDto createCredential(CreateProviderCredentialRequestDto request);

    /**
     * Disables a provider credential by ID.
     *
     * @param credentialId identifier of the credential
     */
    void disableCredential(UUID credentialId);

    /**
     * Discovers models available for a given credential.
     *
     * @param credentialId identifier of the credential
     * @return list of discovered models
     */
    List<DiscoveredModelDto> discoverModels(UUID credentialId);

    /**
     * Executes a connectivity test for a model using a credential.
     *
     * @param credentialId identifier of the credential
     * @param request      test parameters
     * @return test outcome
     */
    TestModelResponseDto testModel(UUID credentialId, TestModelRequestDto request);
}
