package ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Summary of an LLM provider supported by the upstream LLM service.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProviderSummaryDto {

    /**
     * Unique key of the provider (e.g., anthropic, openai).
     */
    @JsonProperty("provider_key")
    @JsonAlias({"providerKey", "provider_key"})
    private String providerKey;

    /**
     * Human-readable display name.
     */
    @JsonProperty("display_name")
    @JsonAlias({"displayName", "display_name"})
    private String displayName;

    /**
     * Operational status of the provider.
     */
    private String status;
}
