package ar.edu.utn.frc.tup.p4.reporting.services.dynamic;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;

/**
 * Port the engine asks the metric catalog through (US-15). While the
 * context has no catalog, the availability table of the engine applies.
 */
public interface ReportMetricAvailability {

    /**
     * Tells whether the source contract of a metric is available today.
     *
     * @param metric metric of the allow-list
     * @return true when the catalog offers the metric as available
     */
    boolean isAvailable(ReportMetric metric);
}
