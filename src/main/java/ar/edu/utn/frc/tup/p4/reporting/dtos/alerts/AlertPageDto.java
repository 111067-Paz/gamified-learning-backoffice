package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Collections;
import java.util.List;

/**
 * Paginated response wrapper for alert items.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertPageDto {

    /** Current page content items. */
    @Builder.Default
    private List<AlertResponseDto> items = Collections.emptyList();

    /** Current zero-based page number. */
    private int page;

    /** Number of items requested per page. */
    private int size;

    /** Total elements matching query across all pages. */
    @JsonProperty("total_elements")
    private long totalElements;

    /** Total pages calculated from total elements and page size. */
    @JsonProperty("total_pages")
    private int totalPages;
}
