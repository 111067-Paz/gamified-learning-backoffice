package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.MetricAvailability;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetricInfoDto;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportMetricCatalogService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class CatalogReportMetricAvailabilityTest {

    @Mock
    private ReportMetricCatalogService reportMetricCatalogService;

    @InjectMocks
    private CatalogReportMetricAvailability availability;

    private static ReportMetricInfoDto entry(ReportMetric metric, MetricAvailability metricAvailability) {
        return ReportMetricInfoDto.builder().metric(metric).sourceTeam("T03").availability(metricAvailability)
                .build();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(MetricAvailability.class)
    @DisplayName("isAvailable - only a metric the catalog offers as AVAILABLE can run")
    void isAvailable_catalogEntry_isTrueOnlyWhenAvailable(MetricAvailability catalogAnswer) {
        // GIVEN
        when(reportMetricCatalogService.listMetrics()).thenReturn(List.of(
                entry(ReportMetric.APPROVAL_RATE, MetricAvailability.AVAILABLE),
                entry(ReportMetric.WEEKLY_ACTIVITY, catalogAnswer)));

        // WHEN
        boolean available = availability.isAvailable(ReportMetric.WEEKLY_ACTIVITY);

        // THEN
        assertEquals(catalogAnswer == MetricAvailability.AVAILABLE, available);
    }

    @Test
    @DisplayName("isAvailable - metric missing from the catalog: not available (fail closed)")
    void isAvailable_metricMissingFromTheCatalog_isFalse() {
        // GIVEN
        when(reportMetricCatalogService.listMetrics()).thenReturn(List.of(
                entry(ReportMetric.APPROVAL_RATE, MetricAvailability.AVAILABLE)));

        // WHEN
        boolean available = availability.isAvailable(ReportMetric.XP_EARNED);

        // THEN
        assertFalse(available);
    }

    @Test
    @DisplayName("isAvailable - the catalog is asked on every call, so an agreed contract shows without a deploy")
    void isAvailable_contractGetsAgreed_followsTheCatalogWithoutCaching() {
        // GIVEN
        when(reportMetricCatalogService.listMetrics())
                .thenReturn(List.of(entry(ReportMetric.DROPOUT_RATE, MetricAvailability.AWAITING_CONTRACT)))
                .thenReturn(List.of(entry(ReportMetric.DROPOUT_RATE, MetricAvailability.AVAILABLE)));

        // WHEN
        boolean before = availability.isAvailable(ReportMetric.DROPOUT_RATE);
        boolean after = availability.isAvailable(ReportMetric.DROPOUT_RATE);

        // THEN
        assertFalse(before);
        assertTrue(after);
        verify(reportMetricCatalogService, times(2)).listMetrics();
    }
}
