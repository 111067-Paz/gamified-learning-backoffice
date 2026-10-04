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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Aggregation and source resolution tests for {@link DataFreshnessProviderImpl}
 * (HU10, 10-M2).
 * Verifies global asOf resolution, mixed freshness statuses, and input
 * validation.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for DataFreshnessProviderImpl multi-source behavior")
class DataFreshnessProviderBoundaryTest {

    private static final OffsetDateTime REFERENCE_NOW =
            OffsetDateTime.of(2026, 10, 3, 15, 0, 0, 0, ZoneOffset.UTC);
    private static final int DEFAULT_THRESHOLD = 15;

    @Mock
    private IngestionStatsQuery ingestionStatsQuery;

    private DataFreshnessProviderImpl provider;

    @BeforeEach
    void setUp() {
        provider = new DataFreshnessProviderImpl(ingestionStatsQuery);
    }

    private static SourceIngestionStatsDto createStats(
            String team, OffsetDateTime lastEventAt, Long minutesAgo,
            boolean isStale, int threshold) {
        return SourceIngestionStatsDto.builder()
                .sourceTeam(team)
                .lastEventAt(lastEventAt)
                .minutesSinceLastEvent(minutesAgo)
                .stale(isStale)
                .thresholdMinutes(threshold)
                .build();
    }

    private void givenStats(SourceIngestionStatsDto... sourceStats) {
        when(ingestionStatsQuery.findAllSourceStats())
                .thenReturn(List.of(sourceStats));
    }

    @Test
    @DisplayName("freshnessOf: multiple fresh sources resolves asOf to the oldest event")
    void freshnessOf_multipleFreshSources_resolvesOldestAsOf() {
        // GIVEN: T03 event at T-10m and T02 event at T-5m
        final OffsetDateTime timeT03 = REFERENCE_NOW.minusMinutes(10);
        final OffsetDateTime timeT02 = REFERENCE_NOW.minusMinutes(5);
        givenStats(
                createStats("T03", timeT03, 10L, false, DEFAULT_THRESHOLD),
                createStats("T02", timeT02, 5L, false, DEFAULT_THRESHOLD)
        );

        // WHEN: Freshness is queried for both T03 and T02
        final DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T02"));

        // THEN: Whole report is FRESH, dated by the oldest event (T03 at T-10m)
        assertNotNull(result);
        assertFalse(result.isStale());
        assertEquals(timeT03, result.getAsOf());
        assertEquals(DEFAULT_THRESHOLD, result.getThresholdMinutes());
        assertEquals(2, result.getSources().size());
        assertEquals(List.of(FreshnessStatus.FRESH, FreshnessStatus.FRESH),
                result.getSources().stream().map(SourceFreshnessDto::getStatus).toList());
    }

    @Test
    @DisplayName("freshnessOf: single stale source marks the whole report as STALE")
    void freshnessOf_oneStaleSource_makesEntireReportStale() {
        // GIVEN: T03 is fresh (T-10m) but T02 is stale (T-20m)
        final OffsetDateTime timeT03 = REFERENCE_NOW.minusMinutes(10);
        final OffsetDateTime timeT02 = REFERENCE_NOW.minusMinutes(20);
        givenStats(
                createStats("T03", timeT03, 10L, false, DEFAULT_THRESHOLD),
                createStats("T02", timeT02, 20L, true, DEFAULT_THRESHOLD)
        );

        // WHEN: Freshness is queried for both T03 and T02
        final DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T02"));

        // THEN: Entire report is STALE, and asOf is dated by the oldest event (T02)
        assertNotNull(result);
        assertTrue(result.isStale());
        assertEquals(timeT02, result.getAsOf());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.STALE, result.getSources().get(1).getStatus());
    }

    @Test
    @DisplayName("freshnessOf: mixed fresh and NO_EVENTS sources marks report STALE but preserves fresh asOf")
    void freshnessOf_mixedFreshAndNoEvents_isStaleAndPreservesFreshAsOf() {
        // GIVEN: T03 has fresh events, while T05 has no events in stats
        final OffsetDateTime timeT03 = REFERENCE_NOW.minusMinutes(5);
        givenStats(
                createStats("T03", timeT03, 5L, false, DEFAULT_THRESHOLD)
        );

        // WHEN: Freshness is queried for both T03 and T05
        final DataFreshnessDto result = provider.freshnessOf(List.of("T03", "T05"));

        // THEN: Report is STALE because T05 has no events, but asOf is from T03
        assertNotNull(result);
        assertTrue(result.isStale());
        assertEquals(timeT03, result.getAsOf());
        assertEquals(FreshnessStatus.FRESH, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(1).getStatus());
    }

    @Test
    @DisplayName("freshnessOf: all requested sources having NO_EVENTS returns null asOf")
    void freshnessOf_allSourcesNoEvents_returnsNullAsOf() {
        // GIVEN: Stats contains T03, but caller queries unknown teams T10 and T11
        givenStats(
                createStats("T03", REFERENCE_NOW.minusMinutes(5), 5L, false, DEFAULT_THRESHOLD)
        );

        // WHEN: Freshness is queried for T10 and T11
        final DataFreshnessDto result = provider.freshnessOf(List.of("T10", "T11"));

        // THEN: Both are NO_EVENTS, report is STALE, asOf is null
        assertNotNull(result);
        assertTrue(result.isStale());
        assertNull(result.getAsOf());
        assertEquals(2, result.getSources().size());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(0).getStatus());
        assertEquals(FreshnessStatus.NO_EVENTS, result.getSources().get(1).getStatus());
    }

    @Test
    @DisplayName("freshnessOf: thresholdMinutes is read directly from existing stats DTO")
    void freshnessOf_thresholdMinutes_readFromStatsDto() {
        // GIVEN: Ingestion stats configured with custom 30-minute threshold
        final int customThreshold = 30;
        givenStats(
                createStats("T03", REFERENCE_NOW.minusMinutes(12), 12L, false, customThreshold)
        );

        // WHEN: Freshness is queried for T03
        final DataFreshnessDto result = provider.freshnessOf(List.of("T03"));

        // THEN: Result reflects threshold 30 without re-querying global parameters
        assertNotNull(result);
        assertEquals(customThreshold, result.getThresholdMinutes());
        assertFalse(result.isStale());
    }

    private static Stream<Collection<String>> invalidSources() {
        return Stream.of(
                null,
                List.of(),
                Arrays.asList("   ", "", null)
        );
    }

    @ParameterizedTest(name = "invalid sources: {0}")
    @MethodSource("invalidSources")
    @DisplayName("freshnessOf: invalid source arguments throw IllegalArgumentException")
    void freshnessOf_invalidSourceArguments_throwsIllegalArgumentException(
            final Collection<String> sources) {
        // GIVEN & WHEN & THEN
        final IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> provider.freshnessOf(sources)
        );
        assertEquals("A report must declare at least one source team", ex.getMessage());
        verifyNoInteractions(ingestionStatsQuery);
    }
}
