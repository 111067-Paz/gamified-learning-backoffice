package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class ReportPeriodResolverTest {

    private static final ZoneId CORDOBA = ZoneId.of("America/Argentina/Cordoba");

    /** Friday 2026-10-02 at 12:00 in Cordoba (UTC-3): "today" of most tests. */
    private static final String NOON_IN_CORDOBA = "2026-10-02T15:00:00Z";

    @Mock
    private ObjectProvider<Clock> clockProvider;

    private ReportPeriodResolver resolverAt(String instant, ReportEngineProperties properties) {
        when(clockProvider.getIfAvailable(any())).thenReturn(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
        return new ReportPeriodResolver(properties, clockProvider);
    }

    private ReportPeriodResolver resolverAt(String instant) {
        return resolverAt(instant, new ReportEngineProperties());
    }

    @ParameterizedTest(name = "from={0} to={1} gives {2}..{3}")
    @CsvSource({
        "          ,           , 2026-09-03, 2026-10-02", // no dates: last 30 days ending today
        "          , 2026-06-30, 2026-06-01, 2026-06-30", // only the end: starts 29 days before it
        "          , 2026-12-31, 2026-12-02, 2026-12-31", // an end in the future is accepted
        "2026-08-15,           , 2026-08-15, 2026-10-02", // only the start: ends today
        "2026-03-01, 2026-04-15, 2026-03-01, 2026-04-15"  // both dates: kept as they are
    })
    @DisplayName("resolve - missing dates are filled with the defaults")
    void resolve_optionalDates_fillsDefaults(LocalDate from, LocalDate to, LocalDate expectedFrom, LocalDate expectedTo) {
        // GIVEN
        ReportPeriodResolver resolver = resolverAt(NOON_IN_CORDOBA);

        // WHEN
        ReportPlan.Period period = resolver.resolve(from, to);

        // THEN
        assertEquals(expectedFrom, period.from());
        assertEquals(expectedTo, period.to());
    }

    @ParameterizedTest(name = "from={0} to={1}")
    @CsvSource({
        "2026-04-04, 2026-09-30",
        "2026-04-06,           " // open end: today is the day number 180
    })
    @DisplayName("resolve - a period of exactly 180 days is accepted")
    void resolve_exactlyMaximumPeriod_isAccepted(LocalDate from, LocalDate to) {
        // GIVEN
        ReportPeriodResolver resolver = resolverAt(NOON_IN_CORDOBA);

        // WHEN
        ReportPlan.Period period = resolver.resolve(from, to);

        // THEN
        assertEquals(from, period.from());
        assertEquals(180, ChronoUnit.DAYS.between(period.from(), period.to()) + 1);
    }

    @ParameterizedTest(name = "from={0} to={1}")
    @CsvSource({
        "2026-04-03, 2026-09-30",
        "2026-04-05,           " // open end: today is the day number 181
    })
    @DisplayName("resolve - a period of 181 days answers 422")
    void resolve_oneDayOverMaximum_throwsBusinessRuleViolation(LocalDate from, LocalDate to) {
        // GIVEN
        ReportPeriodResolver resolver = resolverAt(NOON_IN_CORDOBA);

        // WHEN
        BusinessRuleViolationException thrown = assertThrows(BusinessRuleViolationException.class,
                () -> resolver.resolve(from, to));

        // THEN
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, thrown.getStatusCode());
        assertEquals("The period covers 181 days and the maximum is 180", thrown.getReason());
    }

    @ParameterizedTest(name = "from={0} to={1}")
    @CsvSource({
        "2026-09-10, 2026-09-09, The period must not end before it starts",
        "2026-10-03,           , The period must not start after today" // open end: the start is tomorrow
    })
    @DisplayName("resolve - a period that ends before it starts answers 400")
    void resolve_endBeforeStart_throwsInvalidDefinition(LocalDate from, LocalDate to, String message) {
        // GIVEN
        ReportPeriodResolver resolver = resolverAt(NOON_IN_CORDOBA);

        // WHEN
        InvalidReportDefinitionException thrown = assertThrows(InvalidReportDefinitionException.class,
                () -> resolver.resolve(from, to));

        // THEN
        assertEquals(HttpStatus.BAD_REQUEST, thrown.getStatusCode());
        assertEquals(message, thrown.getReason());
    }

    @ParameterizedTest(name = "{0}..{1} is [{2}, {3})")
    @CsvSource({
        "2026-09-01, 2026-09-30, 2026-09-01T03:00:00Z, 2026-10-01T03:00:00Z",
        "2026-09-14, 2026-09-14, 2026-09-14T03:00:00Z, 2026-09-15T03:00:00Z" // a single day is 24 hours
    })
    @DisplayName("resolve - the instants cover whole days in the configured zone, end exclusive")
    void resolve_validPeriod_convertsToInstantsInConfiguredZone(LocalDate from, LocalDate to, Instant start,
            Instant end) {
        // GIVEN
        ReportPeriodResolver resolver = resolverAt(NOON_IN_CORDOBA);

        // WHEN
        ReportPlan.Period period = resolver.resolve(from, to);

        // THEN
        assertEquals(start, period.start());
        assertEquals(end, period.end());
        assertEquals(CORDOBA, period.zone());
    }

    @ParameterizedTest(name = "now={0} gives today={1}")
    @CsvSource({
        "2026-10-03T02:59:59Z, 2026-10-02, 2026-10-03T03:00:00Z", // 23:59:59 in Cordoba, already the 3rd in UTC
        "2026-10-03T03:00:00Z, 2026-10-03, 2026-10-04T03:00:00Z"  // 00:00:00 in Cordoba: the day changes
    })
    @DisplayName("resolve - today is taken in the configured zone, not in UTC")
    void resolve_aroundMidnightInCordoba_usesLocalDay(String now, LocalDate today, Instant end) {
        // GIVEN
        ReportPeriodResolver resolver = resolverAt(now);

        // WHEN
        ReportPlan.Period period = resolver.resolve(null, null);

        // THEN
        assertEquals(today, period.to());
        assertEquals(today.minusDays(29), period.from());
        assertEquals(end, period.end());
    }

    @Test
    @DisplayName("resolve - the configured default, maximum and zone are honoured")
    void resolve_customProperties_usesConfiguredValues() {
        // GIVEN: 7 days by default, 10 at most, days in UTC
        ReportEngineProperties properties = new ReportEngineProperties();
        properties.setDefaultPeriodDays(7);
        properties.setMaxPeriodDays(10);
        properties.setZoneId(ZoneOffset.UTC);
        ReportPeriodResolver resolver = resolverAt("2026-10-03T02:59:59Z", properties);

        // WHEN
        ReportPlan.Period period = resolver.resolve(null, null);

        // THEN
        assertEquals(LocalDate.of(2026, 9, 27), period.from());
        assertEquals(LocalDate.of(2026, 10, 3), period.to());
        assertEquals(Instant.parse("2026-09-27T00:00:00Z"), period.start());
        assertEquals(ZoneOffset.UTC, period.zone());
        assertEquals(LocalDate.of(2026, 9, 24), resolver.resolve(LocalDate.of(2026, 9, 24), null).from());
        assertThrows(BusinessRuleViolationException.class, () -> resolver.resolve(LocalDate.of(2026, 9, 23), null));
    }

    @Test
    @DisplayName("resolve - a day with a daylight saving change keeps its real length")
    void resolve_daylightSavingChange_usesZoneRulesNotFixedOffset() {
        // GIVEN: New York leaves daylight saving time on 2026-11-01 (25-hour day)
        ReportEngineProperties properties = new ReportEngineProperties();
        properties.setZoneId(ZoneId.of("America/New_York"));
        ReportPeriodResolver resolver = resolverAt(NOON_IN_CORDOBA, properties);
        LocalDate day = LocalDate.of(2026, 11, 1);

        // WHEN
        ReportPlan.Period period = resolver.resolve(day, day);

        // THEN
        assertEquals(Instant.parse("2026-11-01T04:00:00Z"), period.start());
        assertEquals(Instant.parse("2026-11-02T05:00:00Z"), period.end());
    }

    @Test
    @DisplayName("resolve - without a Clock bean the system clock is used")
    void resolve_noClockBean_usesSystemClock() {
        // GIVEN: the provider has no bean, so it hands back the fallback it is given
        when(clockProvider.getIfAvailable(any())).thenAnswer(call -> call.<Supplier<Clock>>getArgument(0).get());
        ReportPeriodResolver resolver = new ReportPeriodResolver(new ReportEngineProperties(), clockProvider);
        LocalDate before = LocalDate.now(CORDOBA);

        // WHEN
        ReportPlan.Period period = resolver.resolve(null, null);

        // THEN
        LocalDate after = LocalDate.now(CORDOBA);
        assertFalse(period.to().isBefore(before));
        assertFalse(period.to().isAfter(after));
    }
}
