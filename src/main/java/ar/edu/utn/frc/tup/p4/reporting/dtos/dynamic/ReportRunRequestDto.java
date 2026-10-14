package ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// The no-args constructor is marked as the creator, so a body that omits
// page or size is read with their defaults instead of failing (see
// ReportConfigDto).
/**
 * Request to run a dynamic report (US-15). It carries either a saved
 * template or an inline configuration, never both.
 */
@Getter
@Setter
@NoArgsConstructor(onConstructor_ = @JsonCreator)
@AllArgsConstructor
@Builder
public class ReportRunRequestDto {

    /** Smallest page size accepted. */
    public static final int MIN_PAGE_SIZE = 1;

    /** Largest page size accepted. */
    public static final int MAX_PAGE_SIZE = 100;

    /** Page size used when the client sends none. */
    public static final int DEFAULT_PAGE_SIZE = 50;

    /** Saved template to run, or null when the config is inline. */
    @JsonProperty("template_id")
    private Long templateId;

    /** Inline configuration, or null when a template is given. */
    @Valid
    private ReportConfigDto config;

    /** Zero-based page of the result. */
    @Min(0)
    @Schema(description = "Zero-based page", defaultValue = "0", minimum = "0")
    private int page;

    /** Rows per page. */
    @Min(MIN_PAGE_SIZE)
    @Max(MAX_PAGE_SIZE)
    @Schema(description = "Rows per page", defaultValue = "50", minimum = "1", maximum = "100")
    @Builder.Default
    private int size = DEFAULT_PAGE_SIZE;

    /**
     * Tells whether the request names exactly one source to run.
     *
     * @return true when either the template id or the config is present, not both
     */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "Exactly one of template_id or config is required")
    public boolean isTemplateXorConfig() {
        return (templateId != null) != (config != null);
    }
}
