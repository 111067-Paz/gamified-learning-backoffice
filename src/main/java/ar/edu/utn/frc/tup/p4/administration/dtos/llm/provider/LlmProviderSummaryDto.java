package ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * Minimal view of an LLM provider shared with other slices. It never carries
 * the API key.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LlmProviderSummaryDto {

    /** Provider identifier. */
    private UUID id;

    /** Unique provider name, e.g. "anthropic". */
    private String name;

    /** Provider status, e.g. "ACTIVE". */
    private String status;

    /**
     * Reference to the secret in Vault, e.g. "vault:secret/tpi/llm/anthropic".
     * Never the key itself.
     */
    private String credentialRef;
}
