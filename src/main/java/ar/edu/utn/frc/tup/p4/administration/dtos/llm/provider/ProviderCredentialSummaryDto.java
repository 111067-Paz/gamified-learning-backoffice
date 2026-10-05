package ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider;

import java.time.Instant;
import java.util.UUID;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Summary of an LLM provider credential registered on the upstream service,
 * excluding any secret material.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProviderCredentialSummaryDto {

    /**
     * Unique identifier of the credential.
     */
    @JsonProperty("credential_id")
    private UUID credentialId;

    /**
     * Provider key to which this credential belongs.
     */
    @JsonProperty("provider_key")
    private String providerKey;

    /**
     * Human-readable label for this credential.
     */
    @JsonProperty("display_name")
    private String displayName;

    /**
     * Current status (e.g., ACTIVE, DISABLED).
     */
    private String status;

    /**
     * Timestamp when the credential was created.
     */
    @JsonProperty("created_at")
    private Instant createdAt;
}
