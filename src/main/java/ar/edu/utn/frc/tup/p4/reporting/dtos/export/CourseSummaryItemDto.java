package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * One course of an ORGANIZATION_SUMMARY export, as the caller sent it. The
 * job stores the name, status and dates course-service answers for it; with
 * the verification off, the ones sent, and the file says so.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseSummaryItemDto {

    /** Maximum length of the cohort identifier. */
    public static final int MAX_ID_LENGTH = 64;

    /** Maximum length of the course name. */
    public static final int MAX_NAME_LENGTH = 200;

    /** Maximum length of the cohort label. */
    public static final int MAX_COHORT_LENGTH = 100;

    /** Identifier of the cohort, as the courses service names it. */
    @NotBlank(message = "courses[].id is mandatory")
    @Size(max = MAX_ID_LENGTH, message = "courses[].id must have at most 64 characters")
    private String id;

    /** Name of the course. */
    @NotBlank(message = "courses[].name is mandatory")
    @Size(max = MAX_NAME_LENGTH, message = "courses[].name must have at most 200 characters")
    private String name;

    /** Cohort label, e.g. 2026-P4-A. */
    @Size(max = MAX_COHORT_LENGTH, message = "courses[].cohort must have at most 100 characters")
    private String cohort;

    /** Lifecycle status of the cohort. */
    @Pattern(regexp = "DRAFT|ACTIVE|ARCHIVED", message = "courses[].status must be DRAFT, ACTIVE or ARCHIVED")
    private String status;

    /** Planned start date. */
    @JsonProperty("start_date")
    private LocalDate startDate;

    /** Planned end date. */
    @JsonProperty("end_date")
    private LocalDate endDate;
}
