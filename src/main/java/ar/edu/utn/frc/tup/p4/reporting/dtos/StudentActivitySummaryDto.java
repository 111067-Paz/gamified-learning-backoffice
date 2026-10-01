package ar.edu.utn.frc.tup.p4.reporting.dtos;

import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Data Transfer Object representing aggregated activity metrics and risk level for a student.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentActivitySummaryDto {

    /** Unique course identifier. */
    private String courseId;

    /** Unique student identifier. */
    private String studentId;

    /** Instant of the last recorded activity or challenge submission. */
    private OffsetDateTime lastActivityAt;

    /** Total challenge attempts submitted by the student. */
    private Integer attempts;

    /** Total challenges passed by the student. */
    private Integer passed;

    /** Total challenges failed by the student. */
    private Integer failed;

    /** Total times student lives were exhausted (from T08 bank events). */
    private Integer livesExhausted;

    /** Current academic risk classification level (GREEN, YELLOW, RED). */
    private RiskLevel riskLevel;

    /** Descriptors of triggers contributing to risk level. */
    private String riskFactors;

    /** Instant when the risk classification was last computed. */
    private OffsetDateTime riskComputedAt;

    /** Previous risk classification level before the last computation. */
    private RiskLevel previousRiskLevel;
}
