package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Payload of the STUDENT_AT_HIGH_RISK integration event.
 * Sent when a student transitions into the RED risk level.
 * Free of PII (identifiers, metrics and suggested action).
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StudentAtHighRiskEventPayload {

    /** Unique course/cohort identifier. */
    @JsonProperty("course_id")
    private String courseId;

    /** Unique student identifier. */
    @JsonProperty("student_id")
    private String studentId;

    /** Academic risk level representation (e.g. "CRITICO_ROJO" or "RED"). */
    @JsonProperty("risk_level")
    private String riskLevel;

    /** Number of elapsed days of student inactivity. */
    @JsonProperty("inactivity_days")
    private Long inactivityDays;

    /** Rate of failed challenge attempts as a fraction between 0.0 and 1.0. */
    @JsonProperty("failed_attempts_rate")
    private Double failedAttemptsRate;

    /** Comma-separated descriptors of contributing risk factors. */
    @JsonProperty("risk_factors")
    private String riskFactors;

    /** Recommended pedagogical action for teaching staff. */
    @JsonProperty("suggested_action")
    @Builder.Default
    private String suggestedAction = "Intervencion docente recomendada";

    /** Instant when the high risk transition was detected. */
    @JsonProperty("occurred_at")
    private OffsetDateTime occurredAt;
}
