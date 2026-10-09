package ar.edu.utn.frc.tup.p4.reporting.dtos.access;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Answer of course-service (T02) to GET /course-cohorts/{id}/membership?user_id=,
 * read in snake_case. Role and status are plain text, so a value that T02 adds
 * later never breaks the read: an unknown role simply is not a teacher role.
 */
@Getter
@Setter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class T02CohortMembershipDto {

    /** Cohort the answer is about. */
    @JsonProperty("course_cohort_id")
    private String courseCohortId;

    /** Lifecycle status of the cohort (DRAFT, ACTIVE or ARCHIVED). */
    @JsonProperty("cohort_status")
    private String cohortStatus;

    /** Role of the user in the cohort; null when the user is not a member. */
    private String role;

    /** Whether the user may read the cohort. */
    @JsonProperty("can_read")
    private Boolean canRead;

    /** Whether the user may change the cohort. */
    @JsonProperty("can_write")
    private Boolean canWrite;
}
