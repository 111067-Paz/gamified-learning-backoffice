package ar.edu.utn.frc.tup.p4.administration.dtos.llm.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Deploy payload as llm-service (T07) accepts it under
 * {@code /admin/provider-credentials/{credentialId}/deployments}, kept apart
 * from the frozen facade DTO ({@link DeployModelRequestDto}) so the T07 wire
 * never leaks to the ADMIN screen. The field names follow the contract;
 * validate against the T07 OpenAPI, which prevails on any detail.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class T07DeployModelRequestDto {

    /** Model name, e.g. "claude-sonnet". */
    private String model;

    /** Model version, e.g. "2026-06". */
    private String version;

    /** Function the model is configured for, wire value of {@link LlmFunction}. */
    private String function;

    /** Sampling temperature. */
    private BigDecimal temperature;

    /** Maximum tokens per call. */
    private Integer maxTokens;
}
