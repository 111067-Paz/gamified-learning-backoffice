package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.UUID;

/**
 * Payload of {@code MANUAL_STUDENT_NOTICE_REQUESTED} to notifications (T11).
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualStudentNoticeRequestedPayloadDto {

    /** Identifier of the stored notice dispatch. */
    @JsonProperty("notice_id")
    private UUID noticeId;

    /** Course the student belongs to. */
    @JsonProperty("course_id")
    private String courseId;

    /** Student who receives the notice. */
    @JsonProperty("student_id")
    private UUID studentId;

    /** Reason typed by the teacher. */
    @JsonProperty("reason")
    private String reason;

    /** User who requested the notice. */
    @JsonProperty("requested_by")
    private String requestedBy;

    /** Source of the notice for routing. */
    @JsonProperty("source")
    private String source;
}
