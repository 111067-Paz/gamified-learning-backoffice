package ar.edu.utn.frc.tup.p4.reporting.dtos.panel;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.freshness.DataFreshnessDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Teacher panel of one course (HU12): students with their risk level and
 * the course aggregates. It never contains data from other courses.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TeacherPanelResponseDto {

    /** Course the panel belongs to. */
    @JsonProperty("course_id")
    private String courseId;

    /** Students of the course with their risk level and factors. */
    @Builder.Default
    private List<StudentActivitySummaryDto> students = List.of();

    /** Number of students per risk level. */
    @Builder.Default
    @JsonProperty("risk_distribution")
    private Map<RiskLevel, Long> riskDistribution = Map.of();

    /** Approval rate of this course only, or null when not computable. */
    @JsonProperty("course_approval_rate")
    private BigDecimal courseApprovalRate;

    /** Freshness of the data behind this report (HU10), computed at read time. */
    private DataFreshnessDto freshness;

    /** Effective PAR-12 of the cohort (HU24): the hearts to draw per student. */
    @JsonProperty("lives_config")
    private CohortLivesConfigDto livesConfig;
}
