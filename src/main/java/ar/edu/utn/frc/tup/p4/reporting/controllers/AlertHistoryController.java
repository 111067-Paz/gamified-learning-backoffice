package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.configs.security.SecurityExpressions;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertPageDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertPageQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertSummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Additive endpoints: existing array contracts remain unchanged. */
@RestController
@RequiredArgsConstructor
@RequestMapping({"${app.api.private-path:/api/backoffice}/reports/alerts", "/api/reports/alerts"})
@PreAuthorize(SecurityExpressions.ADMIN)
public class AlertHistoryController {
    /** Scoped, read-only history queries. */
    private final AlertHistoryService history;

    /**
     * Reads the visible threshold alert window.
     * @param query page, size and filters
     * @return matching window
     */
    @GetMapping("/history/page")
    @Operation(summary = "Page alert history (ADMIN)")
    public AlertPageDto<AlertResponseDto> alerts(@Valid @ModelAttribute final AlertPageQueryDto query) {
        return history.alerts(query);
    }

    /**
     * Reads the visible manual alert window.
     * @param query page, size and optional course
     * @return matching window
     */
    @GetMapping("/manual/page")
    @Operation(summary = "Page manual alert history (ADMIN)")
    public AlertPageDto<ManualAlertResponseDto> manual(@Valid @ModelAttribute final AlertPageQueryDto query) {
        return history.manual(query);
    }

    /**
     * Reads counters for the alert panel.
     * @return active and manual alert counts
     */
    @GetMapping("/summary")
    @Operation(summary = "Count alert panel badges (ADMIN)")
    public AlertSummaryDto summary() {
        return history.summary();
    }
}
