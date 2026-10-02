package ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Saved report template (US-15). Only its owner can read or change it. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ReportTemplateDto {

    /** Template identifier, null before it is saved. */
    private Long id;

    /** Name given by the owner. */
    private String name;

    /** Course the template belongs to, or null for the platform. */
    private String courseId;

    /** Saved report definition. */
    private ReportConfigDto config;

    /** True when the owner marked the template as favorite. */
    private boolean favorite;
}
