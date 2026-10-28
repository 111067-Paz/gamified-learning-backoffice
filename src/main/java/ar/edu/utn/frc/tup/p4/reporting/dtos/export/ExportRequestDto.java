package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportConfigDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request payload to trigger an asynchronous report export.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ExportRequestDto {

    /** Type of report to be exported. */
    @NotNull(message = "export_type is mandatory")
    @JsonProperty("export_type")
    private ExportType exportType;

    /** Desired file format (defaults to CSV if null). */
    private ExportFormat format;

    /** Optional course identifier for scoped exports. */
    @JsonProperty("course_id")
    private String courseId;

    /** Optional filters of a PARAMETERS_AUDIT export; refused for any other type. */
    private AuditExportFiltersDto filters;

    /** Saved template of a DYNAMIC_METRICS export; exclusive with config, refused for any other type. */
    @JsonProperty("template_id")
    private Long templateId;

    /** Inline definition of a DYNAMIC_METRICS export; exclusive with template_id, refused for any other type. */
    @Valid
    private ReportConfigDto config;
}
