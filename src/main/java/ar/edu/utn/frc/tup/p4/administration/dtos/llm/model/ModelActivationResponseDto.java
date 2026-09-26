package ar.edu.utn.frc.tup.p4.administration.dtos.llm.model;

import ar.edu.utn.frc.tup.p4.administration.entities.llm.LlmFunction;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Result of switching the active model of a function (manual activation or
 * drift fallback).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ModelActivationResponseDto {

    /** Function whose active model changed. */
    private LlmFunction function;

    /** Model that is now ACTIVE. */
    private LlmModelResponseDto activated;

    /** Model that was ACTIVE before the switch, or null when there was none. */
    private LlmModelResponseDto previous;

    /** Reason of the switch: MANUAL_SWITCH or DRIFT_FALLBACK. */
    private String reason;
}
