package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** Bounded query parameters; translated labels are resolved by the client. */
@Getter
@Setter
public class AlertPageQueryDto {
    /** First page is zero. */
    @Min(0)
    private int page;
    /** Largest supported window. */
    public static final int MAX_SIZE = 100;
    /** Default window size. */
    private static final int DEFAULT_SIZE = 10;
    /** Requested window size. */
    @Min(1)
    @Max(MAX_SIZE)
    private int size = DEFAULT_SIZE;
    /** Optional lifecycle filter. */
    private AlertStatus status;
    /** Optional exact course filter. */
    @Size(max = 64)
    @JsonProperty("course_id")
    private String courseId;
    /** Restricts results to platform alerts. */
    private boolean platform;
    /** Search in stored descriptions, with literal wildcard handling. */
    @Size(max = 200)
    private String q;
    /** Indicators whose translated names match the search. */
    @Size(max = 6)
    private List<AlertIndicator> indicators = List.of();
    /** Known course names matching the search. */
    @Size(max = 100)
    private List<@Size(max = 64) String> courses = List.of();
    /** Whether the translated global label matches the search. */
    @JsonProperty("global_match")
    private boolean globalMatch;
}
