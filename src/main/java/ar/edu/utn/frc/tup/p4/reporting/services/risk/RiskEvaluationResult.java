package ar.edu.utn.frc.tup.p4.reporting.services.risk;

import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Result of an academic risk classification containing the assigned level and contributing factor descriptors.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RiskEvaluationResult {

    /** Calculated academic risk level. */
    private RiskLevel riskLevel;

    /** List of factor identifiers explaining why this risk level was assigned. */
    @Builder.Default
    private List<String> riskFactors = new ArrayList<>();

    /**
     * Formats the list of risk factors as a comma-separated string, or returns null if empty.
     *
     * @return comma-separated risk factors or null
     */
    public String getJoinedRiskFactors() {
        if (riskFactors == null || riskFactors.isEmpty()) {
            return null;
        }
        return String.join(",", riskFactors);
    }
}
