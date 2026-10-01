package ar.edu.utn.frc.tup.p4.reporting.services.risk;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Value object encapsulating student activity metrics needed for risk evaluation.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentRiskMetrics {

    /** Total challenge attempts submitted by the student. */
    private Integer attempts;

    /** Total challenges passed by the student. */
    private Integer passed;

    /** Total challenges failed by the student. */
    private Integer failed;

    /** Total times student lives were exhausted. */
    private Integer livesExhausted;

    /** Timestamp of the last recorded student activity or submission. */
    private OffsetDateTime lastActivityAt;

    /** Timestamp when the student enrolled in the course (used as activity baseline if no events exist). */
    private OffsetDateTime enrolledAt;
}
