package ar.edu.utn.frc.tup.p4.reporting.dtos.alerts;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import lombok.NoArgsConstructor;

/** Query of GET /reports/alerts/page, with its own sortable fields. */
@NoArgsConstructor
public class AlertHistoryPageQueryDto extends AlertPageQueryDto {

    /** Allowed sort values, any case; blank keeps the current order. */
    public static final String SORT_PATTERN =
            "^(?i)(\\s*|(indicator|status|current_value|triggered_at|notified_at)(,(asc|desc))?)$";

    /** {@inheritDoc} */
    @Override
    @Pattern(regexp = SORT_PATTERN, message = "sort must be one of indicator, status, current_value, "
            + "triggered_at or notified_at, optionally followed by ,asc or ,desc")
    @Schema(description = "Order of the rows: indicator, status, current_value, triggered_at or notified_at, "
            + "optionally followed by ,asc or ,desc. indicator and status order by the stored code. "
            + "Never notified rows go last ascending, first descending. Status, then newest first, by default",
            example = "triggered_at,desc")
    public String getSort() {
        return super.getSort();
    }
}
