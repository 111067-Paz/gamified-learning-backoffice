package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.MetricAvailability;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportMetricCatalogService;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.ReportMetricAvailability;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// The catalog reads the state of the contracts on every call, so a contract
// that gets agreed turns its metrics available without a deploy. A metric
// the catalog does not list is not available: the adapter fails closed.
/**
 * Adapter of {@link ReportMetricAvailability} over the metric catalog of
 * US-15 (15-T1): a metric runs only when the catalog offers it today.
 */
@Component
@RequiredArgsConstructor
public class CatalogReportMetricAvailability implements ReportMetricAvailability {

    /** Catalog of the allow-list with the availability of each metric. */
    private final ReportMetricCatalogService reportMetricCatalogService;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isAvailable(ReportMetric metric) {
        return reportMetricCatalogService.listMetrics().stream()
                .anyMatch(info -> info.getMetric() == metric
                        && info.getAvailability() == MetricAvailability.AVAILABLE);
    }
}
