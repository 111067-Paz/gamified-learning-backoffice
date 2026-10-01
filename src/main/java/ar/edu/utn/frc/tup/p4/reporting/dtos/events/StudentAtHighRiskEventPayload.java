package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Payload of the {@code STUDENT_AT_HIGH_RISK} integration event sent to {@code notifications.events}
 * when a student transitions into the RED academic risk classification (CONTRATOS_JSON.md §2.3).
 * Strictly free of PII (contains only identifiers, analytical metrics and suggested action).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentAtHighRiskEventPayload {

    /** Unique course/cohort identifier. */
    private String courseId;

    /** Unique student identifier. */
    private String studentId;

    /** Academic risk level representation (e.g. "CRITICO_ROJO" or "RED"). */
    private String riskLevel;

    /** Number of elapsed days of student inactivity. */
    private Long inactivityDays;

    /** Rate of failed challenge attempts as a fraction between 0.0 and 1.0. */
    private Double failedAttemptsRate;

    /** Comma-separated descriptors of contributing risk factors. */
    private String riskFactors;

    /** Recommended pedagogical action for teaching staff. */
    @Builder.Default
    private String suggestedAction = "Intervencion docente recomendada";

    /** Instant when the high risk transition was detected. */
    private OffsetDateTime occurredAt;
}
