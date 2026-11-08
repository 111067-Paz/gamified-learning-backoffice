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
import lombok.Setter;

/** Request to run a saved or inline dynamic report. */
@Getter
@Setter
@AllArgsConstructor
@Builder
@SuppressWarnings("PMD.UnusedAssignment")
public class ReportRunRequestDto {

    /** Smallest page size accepted. */
    public static final int MIN_PAGE_SIZE = 1;

    /** Largest page size accepted. */
    public static final int MAX_PAGE_SIZE = 1000;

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
    @Schema(description = "Rows per page", defaultValue = "50", minimum = "1", maximum = "1000")
    @Builder.Default
    private int size = DEFAULT_PAGE_SIZE;

    /** Jackson creator that retains the pagination default. */
    @JsonCreator
    public ReportRunRequestDto() {
        this.size = DEFAULT_PAGE_SIZE;
    }

    /**
     * Checks that exactly one report source is present.
     *
     * @return true when either template id or config is present, but not both
     */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "Exactly one of template_id or config is required")
    public boolean isTemplateXorConfig() {
        return (templateId != null) != (config != null);
    }
}
