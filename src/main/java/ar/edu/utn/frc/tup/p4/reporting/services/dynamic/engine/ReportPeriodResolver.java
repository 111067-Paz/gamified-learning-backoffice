package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Map;

/**
 * Resolves the period of a dynamic report (US-15): fills the missing dates,
 * enforces the minimum and maximum length and turns the days into instants
 * of the configured time zone.
 */
@Component
public class ReportPeriodResolver {

    /** Limits, defaults and time zone of the engine. */
    private final ReportEngineProperties properties;

    /** Clock that tells which day is today. */
    private final Clock clock;

    /**
     * Creates the resolver. The system clock is used unless the context
     * publishes a {@link Clock} bean.
     *
     * @param engineProperties limits, defaults and time zone of the engine
     * @param clockProvider clock of the context, if there is one
     */
    public ReportPeriodResolver(ReportEngineProperties engineProperties, ObjectProvider<Clock> clockProvider) {
        this.properties = engineProperties;
        this.clock = clockProvider.getIfAvailable(Clock::systemUTC);
    }

    /**
     * Resolves the period, both ends inclusive. A missing end is today in
     * the configured zone; a missing start gives the default length. An
     * inverted period answers 400 and one out of the limits answers 422.
     * @param from first day requested, or null
     * @param to last day requested, or null
     * @return the period with its days, its instants and its zone
     */
    public ReportPlan.Period resolve(LocalDate from, LocalDate to) {
        ZoneId zone = properties.getZoneId();
        LocalDate lastDay = to != null ? to : LocalDate.now(clock.withZone(zone));
        LocalDate firstDay = from != null ? from : lastDay.minusDays(properties.getDefaultPeriodDays() - 1L);
        if (lastDay.isBefore(firstDay)) {
            throw new InvalidReportDefinitionException(BackofficeErrorCode.BACKOFFICE_REPORT_PERIOD_INVALID,
                    Map.of("from", String.valueOf(firstDay), "to", String.valueOf(lastDay)),
                    to == null ? "The period must not start after today" : "The period must not end before it starts");
        }
        long days = ChronoUnit.DAYS.between(firstDay, lastDay) + 1;
        if (days < properties.getMinPeriodDays()) {
            throw new BusinessRuleViolationException(BackofficeErrorCode.BACKOFFICE_REPORT_PERIOD_INVALID,
                    Map.of("days", days, "min", properties.getMinPeriodDays()),
                    "PERIOD_TOO_SHORT: The period covers %d days and the minimum is %d"
                            .formatted(days, properties.getMinPeriodDays()));
        }
        if (days > properties.getMaxPeriodDays()) {
            throw new BusinessRuleViolationException(BackofficeErrorCode.BACKOFFICE_REPORT_PERIOD_TOO_LONG,
                    Map.of("days", days, "max", properties.getMaxPeriodDays()),
                    "The period covers %d days and the maximum is %d".formatted(days, properties.getMaxPeriodDays()));
        }
        Instant start = firstDay.atStartOfDay(zone).toInstant();
        Instant end = lastDay.plusDays(1).atStartOfDay(zone).toInstant();
        return new ReportPlan.Period(firstDay, lastDay, start, end, zone);
    }
}
