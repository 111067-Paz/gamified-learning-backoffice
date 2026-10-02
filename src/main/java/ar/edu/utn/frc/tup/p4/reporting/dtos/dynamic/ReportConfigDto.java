package ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic;

import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

/**
 * Definition of a dynamic report (US-15): what to compute, how to group it
 * and over which course and period. Shared by runs and saved templates.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReportConfigDto {

    /** Course to report on, or null for the whole platform (ADMIN only). */
    private String courseId;

    /** Metrics to compute; they are also the columns of the result. */
    @Builder.Default
    private List<ReportMetric> metrics = List.of();

    /** Dimensions to group by. */
    @Builder.Default
    private List<ReportDimension> groupBy = List.of();

    /** Optional filter: only students with these risk levels. */
    @Builder.Default
    private List<RiskLevel> riskLevels = List.of();

    /** Start of the period, inclusive. */
    private LocalDate from;

    /** End of the period, inclusive. */
    private LocalDate to;
}
