package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestedEventDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionHealthStatus;
import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestionScope;
import ar.edu.utn.frc.tup.p4.reporting.dtos.SourceIngestionStatsDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestionCounter;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestedEventRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.IngestionCounterRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.SourceEventCount;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestedEventQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionStatsQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ingestion.EventCourseResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Read side of the ingestion monitor (S7, HU08/HU10): per-team counters with
 * their freshness, and the latest accepted events.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IngestionReportServiceImpl implements IngestionStatsQuery, IngestedEventQuery {

    /** Global parameter holding the freshness threshold in minutes. */
    static final String FRESHNESS_PARAMETER_KEY = "PAR-23";

    /** Threshold used while PAR-23 is not configured or holds an invalid value. */
    static final int DEFAULT_THRESHOLD_MINUTES = 15;

    /** Upper bound of the latest-events page. */
    static final int MAX_EVENTS_LIMIT = 200;

    /** Error ratio above which a fresh team is DEGRADED: 5% to the DLT. */
    static final BigDecimal DEGRADED_ERROR_RATIO = new BigDecimal("0.05");

    /** Decimals of the error ratio. */
    static final int ERROR_RATIO_SCALE = 4;

    /** Window of the recent-events count. */
    static final Duration RECENT_EVENTS_WINDOW = Duration.ofHours(1);

    /** Per-team running totals. */
    private final IngestionCounterRepository ingestionCounterRepository;

    /** Append-only store of the accepted events. */
    private final IngestedEventRepository ingestedEventRepository;

    /** Source of PAR-23. */
    private final GlobalParameterService globalParameterService;

    /** Entity to DTO mapping. */
    private final ModelMapper modelMapper;

    /** Course of each event: it tells course events from platform ones. */
    private final EventCourseResolver eventCourseResolver;

    // Deliberately not @Transactional: a missing PAR-23 makes findByKey throw
    // inside its own transaction, which marks any enclosing one rollback-only;
    // the fallback to 15 would then end in UnexpectedRollbackException (500).
    // The counters are the health of each source team, shared by every
    // organization and already shown in their reports (findStatsForReport):
    // backoffice.ingestion.read is an organization permission, so an
    // organization ADMIN reads them too. They carry no event or course data.
    /**
     * Counters and freshness of every source team, sorted by team.
     *
     * @return one entry per source team, empty when none was recorded
     */
    @Override
    public List<SourceIngestionStatsDto> findAllSourceStats() {
        return sourceStats();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<SourceIngestionStatsDto> findStatsForReport() {
        return sourceStats();
    }

    private List<SourceIngestionStatsDto> sourceStats() {
        int thresholdMinutes = freshnessThresholdMinutes();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        Map<String, Long> eventsLastHour = ingestedEventRepository
                .countBySourceTeamReceivedSince(now.minus(RECENT_EVENTS_WINDOW)).stream()
                .collect(Collectors.toMap(SourceEventCount::getSourceTeam, SourceEventCount::getEvents));
        return ingestionCounterRepository.findAllByOrderBySourceTeamAsc().stream()
                .map(counter -> toStats(counter, thresholdMinutes, now,
                        eventsLastHour.getOrDefault(counter.getSourceTeam(), 0L)))
                .toList();
    }

    /**
     * Latest accepted events, newest first. An organization caller only sees
     * the events of its organization; the platform sees every event.
     *
     * @param sourceTeam team to filter by; null or blank returns every team
     * @param limit maximum number of events, between 1 and 200
     * @return the events, empty when none matches
     */
    @Override
    @Transactional(readOnly = true)
    public List<IngestedEventDto> findLatestEvents(String sourceTeam, int limit) {
        if (limit < 1 || limit > MAX_EVENTS_LIMIT) {
            throw new IllegalArgumentException("limit debe estar entre 1 y " + MAX_EVENTS_LIMIT);
        }
        PageRequest page = PageRequest.of(0, limit);
        String team = sourceTeam == null || sourceTeam.isBlank() ? null : sourceTeam.trim();
        Optional<UUID> organizationId = OrganizationContext.currentOrganizationId();
        List<IngestedEvent> events = organizationId
                .map(orgId -> organizationEvents(orgId, team, page))
                .orElseGet(() -> platformEvents(team, page));
        return events.stream()
                .map(this::toDto)
                .toList();
    }

    private List<IngestedEvent> organizationEvents(UUID organizationId, String team, PageRequest page) {
        return team == null
                ? ingestedEventRepository.findByOrganizationIdOrderByReceivedAtDesc(organizationId, page)
                : ingestedEventRepository.findByOrganizationIdAndSourceTeamOrderByReceivedAtDesc(
                        organizationId, team, page);
    }

    private List<IngestedEvent> platformEvents(String team, PageRequest page) {
        return team == null
                ? ingestedEventRepository.findAllByOrderByReceivedAtDesc(page)
                : ingestedEventRepository.findBySourceTeamOrderByReceivedAtDesc(team, page);
    }

    /**
     * Maps an event and tells if it is of a course or the platform (S3-19).
     *
     * @param event accepted event
     * @return the event without its payload, with its course and scope
     */
    private IngestedEventDto toDto(IngestedEvent event) {
        IngestedEventDto dto = modelMapper.map(event, IngestedEventDto.class);
        String courseId = eventCourseResolver.courseIdOf(event.getPayload());
        dto.setCourseId(courseId);
        dto.setScope(courseId == null ? IngestionScope.PLATFORM : IngestionScope.COURSE);
        return dto;
    }

    /**
     * Freshness threshold from PAR-23, or 15 when missing or not a positive number.
     *
     * @return the threshold in minutes
     */
    @Override
    public int freshnessThresholdMinutes() {
        ParameterResponseDto parameter;
        try {
            parameter = globalParameterService.findByKey(FRESHNESS_PARAMETER_KEY);
        } catch (ParameterNotFoundException e) {
            return DEFAULT_THRESHOLD_MINUTES;
        }
        if (parameter.getValue() instanceof Number minutes && minutes.intValue() > 0) {
            return minutes.intValue();
        }
        log.warn("{} holds an invalid freshness threshold '{}', using {} minutes",
                FRESHNESS_PARAMETER_KEY, parameter.getValue(), DEFAULT_THRESHOLD_MINUTES);
        return DEFAULT_THRESHOLD_MINUTES;
    }

    // A team is fresh while the whole minutes since its last event do not
    // exceed the threshold: with 15, 15 minutes is still fresh and 16 is stale.
    // A team that never published is stale, there is no fresh data from it.
    /**
     * Builds the stats of one team at a given instant.
     * @param counter the team's running totals
     * @param thresholdMinutes freshness threshold in minutes
     * @param now instant the report is computed at
     * @param eventsLastHour events of the team accepted in the hour before now
     * @return the team's stats
     */
    static SourceIngestionStatsDto toStats(IngestionCounter counter, int thresholdMinutes, OffsetDateTime now,
            long eventsLastHour) {
        OffsetDateTime lastEventAt = counter.getLastEventAt();
        Long minutesSinceLastEvent = lastEventAt == null
                ? null
                : Math.max(0L, Duration.between(lastEventAt, now).toMinutes());
        boolean stale = minutesSinceLastEvent == null || minutesSinceLastEvent > thresholdMinutes;
        BigDecimal errorRatio = errorRatio(counter.getEventsProcessed(), counter.getDeadLettered());
        return SourceIngestionStatsDto.builder()
                .sourceTeam(counter.getSourceTeam())
                .lastEventAt(lastEventAt)
                .eventsProcessed(counter.getEventsProcessed())
                .duplicatesDiscarded(counter.getDuplicatesDiscarded())
                .deadLettered(counter.getDeadLettered())
                .stale(stale)
                .minutesSinceLastEvent(minutesSinceLastEvent)
                .thresholdMinutes(thresholdMinutes)
                .eventsLastHour(eventsLastHour)
                .errorRatio(errorRatio)
                .healthStatus(healthStatus(stale, errorRatio))
                .build();
    }

    // Duplicates are redeliveries of events already counted, so they are
    // neither successes nor errors. The ratio is cumulative, like the counters.
    /**
     * Share of the team's events that went to the DLT, rounded half up to 4 decimals.
     *
     * @param eventsProcessed events accepted for the first time
     * @param deadLettered events forwarded to the Dead Letter Topic
     * @return a ratio between 0 and 1, zero when the team has no events
     */
    static BigDecimal errorRatio(long eventsProcessed, long deadLettered) {
        long total = eventsProcessed + deadLettered;
        if (total <= 0) {
            return BigDecimal.ZERO.setScale(ERROR_RATIO_SCALE);
        }
        return BigDecimal.valueOf(deadLettered)
                .divide(BigDecimal.valueOf(total), ERROR_RATIO_SCALE, RoundingMode.HALF_UP);
    }

    // The rounded ratio is compared, so the light always agrees with the
    // number the front shows: 0.0500 is HEALTHY and 0.0501 is DEGRADED.
    /**
     * Health light of a team: STALE wins, then DEGRADED above 5% of errors.
     *
     * @param stale whether the team is past the freshness threshold
     * @param errorRatio the team's rounded error ratio
     * @return the light to show
     */
    static IngestionHealthStatus healthStatus(boolean stale, BigDecimal errorRatio) {
        if (stale) {
            return IngestionHealthStatus.STALE;
        }
        if (errorRatio.compareTo(DEGRADED_ERROR_RATIO) > 0) {
            return IngestionHealthStatus.DEGRADED;
        }
        return IngestionHealthStatus.HEALTHY;
    }
}
