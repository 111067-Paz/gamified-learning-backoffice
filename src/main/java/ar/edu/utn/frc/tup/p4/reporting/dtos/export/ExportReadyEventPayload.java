package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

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
    private UUID exportId;

    /** Identifier of the user who requested the export. */
    private String requesterId;

    /** Course identifier if scoped. */
    private String courseId;

    /** Format of the generated export (e.g. CSV). */
    private String format;

    /** Relative or absolute URL to download the report file. */
    private String downloadUrl;

    /** Timestamp when the download URL expires. */
    private OffsetDateTime expiresAt;
}
