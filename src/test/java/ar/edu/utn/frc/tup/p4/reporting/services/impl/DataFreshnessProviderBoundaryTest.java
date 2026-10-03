package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.SourceIngestionStatsDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.contracts.FreshnessStatus;
import ar.edu.utn.frc.tup.p4.reporting.dtos.freshness.DataFreshnessDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.freshness.SourceFreshnessDto;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionStatsQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Boundary, edge-case and dynamic parameter tests for {@link DataFreshnessProviderImpl} (HU10, 10-M2).
 * Verifies strict threshold behavior (14, 15 and 16 minutes), missing event rows, and dynamic PAR-23 adjustments.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
class DataFreshnessProviderBoundaryTest {

    private static final OffsetDateTime REFERENCE_NOW = OffsetDateTime.of(2026, 10, 3, 15, 0, 0, 0, ZoneOffset.UTC);
    private static final int DEFAULT_PAR23_THRESHOLD = 15;

    @Mock
    private IngestionStatsQuery ingestionStatsQuery;

    private DataFreshnessProviderImpl provider;

    @BeforeEach
    void setUp() {
        provider = new DataFreshnessProviderImpl(ingestionStatsQuery);
    }

    private static SourceIngestionStatsDto stats(String team, Long minutesAgo, int threshold) {
        return SourceIngestionStatsDto.builder()
                .sourceTeam(team)
                .lastEventAt(minutesAgo == null ? null : REFERENCE_NOW.minusMinutes(minutesAgo))
                .minutesSinceLastEvent(minutesAgo)
                .stale(minutesAgo == null || minutesAgo > threshold)
                .thresholdMinutes(threshold)
                .build();
    }

    private void givenStats(SourceIngestionStatsDto... sourceStats) {
        when(ingestionStatsQuery.findAllSourceStats()).thenReturn(List.of(sourceStats));
    }

    // -------------------------------------------------------------------------
    // 1. Boundary tests: 14 min, 15 min (limit), and 16 min against PAR-23 = 15
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Single source at 14 minutes ago (under PAR-23=15): report is FRESH")
    void freshnessOf_fourteenMinutesAgo_isFresh() {
        // GIVEN: Ingestion occurred 14 minutes ago, within the 15-minute threshold
        givenStats(stats("T03", 14L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for T03
        DataFreshnessDto result = provider.freshnessOf(List.of("T03"));

        // THEN: The report is fresh and dated 14 minutes ago
        assertNotNull(result);
        assertFalse(result.isStale());
        assertEquals(DEFAULT_PAR23_THRESHOLD, result.getThresholdMinutes());
        assertEquals(REFERENCE_NOW.minusMinutes(14), result.getAsOf());
        assertEquals(1, result.getSources().size());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(14L, result.getSources().get(0).getMinutesSinceLastEvent());
    }

    @Test
    @DisplayName("Single source at exactly 15 minutes ago (at boundary of PAR-23=15): report is FRESH")
    void freshnessOf_fifteenMinutesAgo_isFreshAtBoundary() {
        // GIVEN: Ingestion occurred exactly at the 15-minute boundary
        givenStats(stats("T03", 15L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for T03
        DataFreshnessDto result = provider.freshnessOf(List.of("T03"));

        // THEN: At 15 minutes, it is not strictly greater than 15, so it remains FRESH
        assertNotNull(result);
        assertFalse(result.isStale());
        assertEquals(DEFAULT_PAR23_THRESHOLD, result.getThresholdMinutes());
        assertEquals(REFERENCE_NOW.minusMinutes(15), result.getAsOf());
        assertEquals(1, result.getSources().size());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(15L, result.getSources().get(0).getMinutesSinceLastEvent());
    }

    @Test
    @DisplayName("Single source at 16 minutes ago (exceeding PAR-23=15): report is STALE")
    void freshnessOf_sixteenMinutesAgo_isStale() {
        // GIVEN: Ingestion occurred 16 minutes ago, exceeding the 15-minute threshold
        givenStats(stats("T03", 16L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for T03
        DataFreshnessDto result = provider.freshnessOf(List.of("T03"));

        // THEN: The report is marked STALE
        assertNotNull(result);
        assertTrue(result.isStale());
        assertEquals(DEFAULT_PAR23_THRESHOLD, result.getThresholdMinutes());
        assertEquals(REFERENCE_NOW.minusMinutes(16), result.getAsOf());
        assertEquals(1, result.getSources().size());
        assertEquals(FreshnessStatus.STALE, result.getSources().get(0).getStatus());
        assertEquals(16L, result.getSources().get(0).getMinutesSinceLastEvent());
    }

    @Test
    @DisplayName("Multiple sources at 14 and 15 minutes (both <= 15): report is FRESH with oldest asOf")
    void freshnessOf_multipleSourcesFourteenAndFifteenMinutes_isFreshWithOldestAsOf() {
        // GIVEN: T03 is at 14 minutes and T02 is at 15 minutes
        givenStats(stats("T03", 14L, DEFAULT_PAR23_THRESHOLD), stats("T02", 15L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for both T03 and T02
        DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T02"));

        // THEN: Whole report is FRESH, dated by the oldest event (15 minutes ago)
        assertNotNull(result);
        assertFalse(result.isStale());
        assertEquals(REFERENCE_NOW.minusMinutes(15), result.getAsOf());
        assertEquals(List.of(FreshnessStatus.FRESH, FreshnessStatus.FRESH),
                result.getSources().stream().map(SourceFreshnessDto::getStatus).toList());
    }

    @Test
    @DisplayName("Multiple sources at 15 and 16 minutes: single stale source makes report STALE")
    void freshnessOf_multipleSourcesFifteenAndSixteenMinutes_isStale() {
        // GIVEN: T03 is at boundary (15m, fresh), T02 is over boundary (16m, stale)
        givenStats(stats("T03", 15L, DEFAULT_PAR23_THRESHOLD), stats("T02", 16L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for both sources
        DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T02"));

        // THEN: Report is STALE and asOf is dated by the oldest event (16 minutes ago)
        assertNotNull(result);
        assertTrue(result.isStale());
        assertEquals(REFERENCE_NOW.minusMinutes(16), result.getAsOf());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.STALE, result.getSources().get(1).getStatus());
    }

    // -------------------------------------------------------------------------
    // 2. Sources without events (NO_EVENTS)
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Source with null lastEventAt row is NO_EVENTS and marks report STALE")
    void freshnessOf_sourceWithNullLastEventAt_isNoEventsAndStale() {
        // GIVEN: Source exists in stats but has never recorded any event
        givenStats(stats("T05", null, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for T05
        DataFreshnessDto result = provider.freshnessOf(List.of("T05"));

        // THEN: Status is NO_EVENTS, asOf is null, and report is STALE
        assertNotNull(result);
        assertTrue(result.isStale());
        assertNull(result.getAsOf());
        assertEquals(1, result.getSources().size());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(0).getStatus());
        assertNull(result.getSources().get(0).getLastEventAt());
        assertNull(result.getSources().get(0).getMinutesSinceLastEvent());
    }

    @Test
    @DisplayName("Source missing entirely from ingestion catalog is treated as NO_EVENTS and marks report STALE")
    void freshnessOf_sourceNotInStatsCatalog_isNoEventsAndStale() {
        // GIVEN: Ingestion stats only have T03, but caller requests T10
        givenStats(stats("T03", 5L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for T10
        DataFreshnessDto result = provider.freshnessOf(List.of("T10"));

        // THEN: T10 is reported as NO_EVENTS and report is STALE
        assertNotNull(result);
        assertTrue(result.isStale());
        assertNull(result.getAsOf());
        assertEquals(1, result.getSources().size());
        assertEquals("T10", result.getSources().get(0).getSourceTeam());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(0).getStatus());
    }

    @Test
    @DisplayName("Combined fresh source and NO_EVENTS source: report is STALE but preserves asOf from fresh source")
    void freshnessOf_mixedFreshAndNoEventsSources_isStaleAndPreservesFreshAsOf() {
        // GIVEN: T03 has fresh events (5m ago), while T05 has never published
        givenStats(stats("T03", 5L, DEFAULT_PAR23_THRESHOLD));

        // WHEN: Freshness is queried for both T03 and T05
        DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T05"));

        // THEN: Report is STALE because T05 has no events, but asOf is dated by T03's last event
        assertNotNull(result);
        assertTrue(result.isStale());
        assertEquals(REFERENCE_NOW.minusMinutes(5), result.getAsOf());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(1).getStatus());
    }

    // -------------------------------------------------------------------------
    // 3. Dynamically modified PAR-23 thresholds
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("When PAR-23 is reduced to 10 minutes: 10m is FRESH and 12m is STALE")
    void freshnessOf_par23ReducedToTenMinutes_recalculatesBoundary() {
        // GIVEN: Admin lowered PAR-23 to 10 minutes
        int customThreshold = 10;
        givenStats(stats("T03", 10L, customThreshold), stats("T02", 12L, customThreshold));

        // WHEN: Freshness is queried for T03 (10m) and T02 (12m)
        DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T02"));

        // THEN: Threshold is 10, T03 is FRESH, T02 is STALE, and report is STALE
        assertNotNull(result);
        assertTrue(result.isStale());
        assertEquals(10, result.getThresholdMinutes());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.STALE, result.getSources().get(1).getStatus());
    }

    @Test
    @DisplayName("When PAR-23 is increased to 30 minutes: 25m is FRESH and 31m is STALE")
    void freshnessOf_par23IncreasedToThirtyMinutes_allowsLargerLag() {
        // GIVEN: Admin raised PAR-23 to 30 minutes
        int customThreshold = 30;
        givenStats(stats("T03", 25L, customThreshold), stats("T02", 31L, customThreshold));

        // WHEN: Freshness is queried for T03
        DataFreshnessDto resultOnlyT03 = provider.freshnessOf(List.of("T03"));

        // THEN: T03 alone at 25m is FRESH under the 30-minute threshold
        assertFalse(resultOnlyT03.isStale());
        assertEquals(30, resultOnlyT03.getThresholdMinutes());
        assertEquals(FreshnessStatus.FRESH, resultOnlyT03.getSources().get(0).getStatus());

        // WHEN: Freshness is queried for both T03 and T02
        DataFreshnessDto resultBoth = provider.freshnessOf(List.of("T03", "T02"));

        // THEN: Report is STALE because T02 is 31m (> 30)
        assertTrue(resultBoth.isStale());
        assertEquals(FreshnessStatus.STALE, resultBoth.getSources().get(1).getStatus());
    }

    @Test
    @DisplayName("When nothing is ingested yet: reads dynamic PAR-23 from query service and marks all NO_EVENTS")
    void freshnessOf_noIngestedRows_readsDynamicPar23FromQuery() {
        // GIVEN: No events ingested in system, PAR-23 currently set to 20 minutes
        givenStats();
        when(ingestionStatsQuery.freshnessThresholdMinutes()).thenReturn(20);

        // WHEN: Freshness is queried for T02 and T03
        DataFreshnessDto result = provider.freshnessOf(List.of("T02", "T03"));

        // THEN: Threshold is dynamically obtained as 20, report is STALE, all sources NO_EVENTS
        assertTrue(result.isStale());
        assertNull(result.getAsOf());
        assertEquals(20, result.getThresholdMinutes());
        assertEquals(2, result.getSources().size());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(1).getStatus());
        verify(ingestionStatsQuery).freshnessThresholdMinutes();
    }

    // -------------------------------------------------------------------------
    // 4. Input sanitization and error handling
    // -------------------------------------------------------------------------

    @Test
    @DisplayName("Calling freshnessOf with null, empty, or blank sources throws IllegalArgumentException")
    void freshnessOf_invalidSourceArguments_throwsIllegalArgumentException() {
        // GIVEN / WHEN / THEN: Null collection
        IllegalArgumentException exNull = assertThrows(IllegalArgumentException.class,
                () -> provider.freshnessOf(null));
        assertEquals("A report must declare at least one source team", exNull.getMessage());

        // GIVEN / WHEN / THEN: Empty collection
        IllegalArgumentException exEmpty = assertThrows(IllegalArgumentException.class,
                () -> provider.freshnessOf(List.of()));
        assertEquals("A report must declare at least one source team", exEmpty.getMessage());

        // GIVEN / WHEN / THEN: Whitespace-only strings
        IllegalArgumentException exBlanks = assertThrows(IllegalArgumentException.class,
                () -> provider.freshnessOf(Arrays.asList("   ", "", null)));
        assertEquals("A report must declare at least one source team", exBlanks.getMessage());

        verifyNoInteractions(ingestionStatsQuery);
    }
}
