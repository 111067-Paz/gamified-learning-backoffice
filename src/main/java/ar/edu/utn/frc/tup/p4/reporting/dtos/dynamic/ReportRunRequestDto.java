package ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Request to run a dynamic report (US-15). It carries either a saved
 * template or an inline configuration, never both.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReportRunRequestDto {

    /** Saved template to run, or null when the config is inline. */
    private Long templateId;

    /** Inline configuration, or null when a template is given. */
    private ReportConfigDto config;

    /** Zero-based page of the result. */
    private int page;

    /** Rows per page. */
    private int size;
}
