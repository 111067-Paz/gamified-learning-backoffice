package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * Payload of the {@code STUDENT_AT_HIGH_RISK} integration event sent to {@code notifications.events}
 * when a student transitions into the RED academic risk classification.
 * Strictly free of PII (contains only identifiers and analytical risk factors).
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

    /** Academic risk level (e.g. "RED"). */
    private String riskLevel;

    /** Comma-separated descriptors of contributing risk factors. */
    private String riskFactors;

    /** Instant when the high risk transition was detected. */
    private OffsetDateTime occurredAt;
}
