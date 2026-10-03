package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Response DTO representing the status and details of an export job.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExportJobResponseDto {

    /** Unique identifier of the export job. */
    private UUID jobId;

    /** Current execution status of the job. */
    private ExportStatus status;

    /** Type of report exported. */
    private ExportType exportType;

    /** Format of the exported file. */
    private ExportFormat format;

    /** Course identifier if the job is scoped. */
    private String courseId;

    /** Relative URL to download the generated file when completed. */
    private String downloadUrl;

    /** Timestamp when the download link expires. */
    private OffsetDateTime expiresAt;

    /** Timestamp when the job was requested. */
    private OffsetDateTime createdAt;

    /** Timestamp when the job completed execution. */
    private OffsetDateTime completedAt;

    /** Error message if the job failed. */
    private String errorMessage;
}
