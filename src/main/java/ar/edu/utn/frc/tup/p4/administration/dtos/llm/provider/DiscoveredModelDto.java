package ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Model discovered dynamically through an active provider credential.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DiscoveredModelDto {

    /**
     * Unique identifier of the model according to the provider (e.g., claude-3-7-sonnet).
     */
    private String modelId;

    /**
     * Human-readable model name.
     */
    private String name;

    /**
     * Optional description or capabilities summary.
     */
    private String description;

    /**
     * Maximum context window tokens supported.
     */
    private Integer contextWindow;
}
