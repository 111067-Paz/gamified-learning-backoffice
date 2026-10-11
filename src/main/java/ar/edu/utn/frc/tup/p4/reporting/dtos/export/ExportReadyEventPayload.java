package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Payload published to notifications.events when an export is ready for download.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExportReadyEventPayload {

    /** Unique identifier of the completed export job. */
    @JsonProperty("export_id")
    private UUID exportId;

    /** Identifier of the user who requested the export. */
    @JsonProperty("requester_id")
    private String requesterId;

    /** Course identifier if scoped. */
    @JsonProperty("course_id")
    private String courseId;

    /** Format of the generated export (e.g. CSV). */
    private String format;

    /** Relative or absolute URL to download the report file. */
    @JsonProperty("download_url")
    private String downloadUrl;

    /** Timestamp when the download URL expires. */
    @JsonProperty("expires_at")
    private OffsetDateTime expiresAt;
}
