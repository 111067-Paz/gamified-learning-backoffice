package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/** Stable, zero-based pagination envelope for alert history. */
@Getter
@AllArgsConstructor
public class AlertPageDto<T> {
    /** Only the requested window. */
    private final List<T> content;
    /** Zero-based page index. */
    private final int page;
    /** Maximum rows in the window. */
    private final int size;
    /** Matching rows across every page. */
    @JsonProperty("total_elements")
    private final long totalElements;
}
