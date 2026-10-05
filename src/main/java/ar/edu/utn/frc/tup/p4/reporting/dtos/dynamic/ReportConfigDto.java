package ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic;

import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.List;

// The no-args constructor is marked as the creator: Jackson 3, which Spring MVC
// uses, would otherwise build the object with the all-args constructor and
// pass null for every omitted field, ignoring the @Builder.Default lists.
/**
 * Definition of a dynamic report (US-15): what to compute, how to group it
 * and over which course and period. Shared by runs and saved templates.
 */
@Getter
@Setter
@NoArgsConstructor(onConstructor_ = @JsonCreator)
@AllArgsConstructor
@Builder
public class ReportConfigDto {

    // Templates saved before the snake_case wire keep camelCase keys in the
    // config column; the aliases still read them, so a course template
    // never turns into a platform-wide one with no dimensions.
    /** Course to report on, or null for the whole platform (ADMIN only). */
    @JsonProperty("course_id")
    @JsonAlias("courseId")
    private String courseId;

    /** Metrics to compute; they are also the columns of the result. */
    @NotEmpty
    @Builder.Default
    private List<ReportMetric> metrics = List.of();

    /** Dimensions to group by. */
    @Builder.Default
    @JsonProperty("group_by")
    @JsonAlias("groupBy")
    private List<ReportDimension> groupBy = List.of();

    /** Optional filter: only students with these risk levels. */
    @Builder.Default
    @JsonProperty("risk_levels")
    @JsonAlias("riskLevels")
    private List<RiskLevel> riskLevels = List.of();

    /** Start of the period, inclusive. */
    private LocalDate from;

    /** End of the period, inclusive. */
    private LocalDate to;

    /**
     * Tells whether the period, when both dates are given, does not end
     * before it starts. The period is optional.
     *
     * @return false only when {@code to} is before {@code from}
     */
    @JsonIgnore
    @Schema(hidden = true)
    @AssertTrue(message = "The period must not end before it starts")
    public boolean isPeriodOrdered() {
        return from == null || to == null || !to.isBefore(from);
    }
}
