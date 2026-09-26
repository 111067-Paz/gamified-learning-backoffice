package ar.edu.utn.frc.tup.p4.administration.services.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.LlmProviderSummaryDto;

import java.util.Optional;
import java.util.UUID;

/**
 * Read port over the LLM providers (implemented by S4, frozen contract).
 * Consumer: S5, to show the provider name in model responses and events.
 */
public interface LlmProviderQuery {

    /**
     * Finds the summary of a provider.
     * @param providerId provider identifier
     * @return the provider summary, or empty when it does not exist
     */
    Optional<LlmProviderSummaryDto> findById(UUID providerId);
}
