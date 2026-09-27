package ar.edu.utn.frc.tup.p4.administration.dtos.llm.model;

import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmFunction;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request to deploy a new evaluator model on the LLM service through a credential.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeployModelRequestDto {

    /** Maximum number of tokens a model may be configured for. */
    private static final int MAX_TOKENS_PER_CALL = 100000;

    /** Credential used to deploy the model. */
    @NotNull
    private UUID credentialId;

    /** Model name, e.g. "claude-sonnet". */
    @NotBlank
    private String modelName;

    /** Model version, e.g. "2026-06". */
    @NotBlank
    private String modelVersion;

    /** Function this model is configured for. */
    @NotNull
    private LlmFunction function;

    /** Sampling temperature between 0 and 2. */
    @NotNull
    @DecimalMin("0.0")
    @DecimalMax("2.0")
    private BigDecimal temperature;

    /** Maximum tokens per call. */
    @NotNull
    @Min(1)
    @Max(MAX_TOKENS_PER_CALL)
    private Integer maxTokens;
}
