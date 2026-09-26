package ar.edu.utn.frc.tup.p4.administration.dtos.llm.model;

import ar.edu.utn.frc.tup.p4.administration.entities.llm.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.LlmModelStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

/** Current state of an LLM model. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LlmModelResponseDto {

    /** Model identifier. */
    private UUID id;

    /** Identifier of the provider that serves the model. */
    private UUID providerId;

    /** Name of the provider that serves the model. */
    private String providerName;

    /** Model name, e.g. "claude-sonnet". */
    private String modelName;

    /** Model version, e.g. "2026-06". */
    private String modelVersion;

    /** Platform function the model is registered for. */
    private LlmFunction function;

    /** Sampling temperature, between 0 and 2. */
    private BigDecimal temperature;

    /** Maximum tokens per response. */
    private Integer maxTokens;

    /** Lifecycle state of the model. */
    private LlmModelStatus status;
}
