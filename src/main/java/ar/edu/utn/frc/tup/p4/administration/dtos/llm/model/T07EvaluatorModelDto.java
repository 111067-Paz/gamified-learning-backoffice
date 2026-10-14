package ar.edu.utn.frc.tup.p4.administration.dtos.llm.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Evaluator model as llm-service (T07) answers under the admin endpoints,
 * kept apart from the frozen facade DTO ({@link LlmModelDto}) so a change in
 * the T07 wire never leaks to the ADMIN screen. The field names follow the
 * contract (path var {@code deploymentId}); validate against the T07 OpenAPI,
 * which prevails on any detail, when it is available.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class T07EvaluatorModelDto {

    /** Deployment id, the path variable of the T07 admin endpoints. */
    private UUID deploymentId;

    /** Provider display name. */
    private String provider;

    /** Model name, e.g. "claude-sonnet". */
    private String model;

    /** Model version, e.g. "2026-06". */
    private String version;

    /** Function the model is configured for, wire value of {@link LlmFunction}. */
    private String function;

    /** Lifecycle status, wire value of {@link LlmModelStatus}. */
    private String status;

    /** Sampling temperature. */
    private BigDecimal temperature;

    /** Maximum tokens per call. */
    private Integer maxTokens;
}
