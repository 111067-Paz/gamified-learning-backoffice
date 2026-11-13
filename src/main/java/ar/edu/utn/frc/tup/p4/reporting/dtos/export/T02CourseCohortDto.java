package ar.edu.utn.frc.tup.p4.reporting.dtos.export;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.Map;

/**
 * The part of the answer of course-service (T02) to
 * GET /api/course/course-cohorts/{id} that an ORGANIZATION_SUMMARY prints,
 * read in snake_case. Everything else in the cohort is ignored.
 */
@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class T02CourseCohortDto {

    /** Cohort identifier. */
    private String id;

    /** Base course identifier in course-service. */
    @JsonProperty("course_base_id")
    private String courseBaseId;

    /** Name of the course the cohort is an edition of. */
    @JsonProperty("course_base_name")
    private String courseBaseName;

    /** Lifecycle status: DRAFT, ACTIVE or ARCHIVED. */
    private String status;

    /** Planned start date. */
    @JsonProperty("start_date")
    private LocalDate startDate;

    /** Planned end date. */
    @JsonProperty("end_date")
    private LocalDate endDate;

    /** Whether AI tutoring is enabled on the cohort. */
    @JsonProperty("ai_enabled")
    private Boolean aiEnabled;

    /** Whether teacher authoring is enabled on the cohort. */
    @JsonProperty("authoring_enabled")
    private Boolean authoringEnabled;

    /** Calibration status reported by T02/T07. */
    @JsonProperty("calibration_status")
    private String calibrationStatus;

    /** Free settings of the cohort; its display name lives here. */
    private Map<String, Object> settings;
}
