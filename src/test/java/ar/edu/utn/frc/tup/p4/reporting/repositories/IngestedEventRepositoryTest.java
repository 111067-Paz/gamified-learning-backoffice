package ar.edu.utn.frc.tup.p4.reporting.repositories;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.reporting.entities.IngestedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Tag;

/**
 * Checks the queries behind the latest-events table and the uniqueness of an
 * ingested event (S7, HU08).
 */
@DataJpaTest
@Tag("unit")
class IngestedEventRepositoryTest {

    private static final String CHALLENGES_TEAM = "T03";
    private static final String COURSES_TEAM = "T02";
    private static final String CHALLENGES_TOPIC = "challenges.events";
    private static final String COURSES_TOPIC = "courses.events";
    private static final OffsetDateTime BASE = OffsetDateTime.of(2026, 9, 26, 12, 0, 0, 0, ZoneOffset.UTC);

    @Autowired
    private IngestedEventRepository repository;

    private IngestedEvent event(String eventId, String sourceTeam, String topic, int minutesAfterBase) {
        IngestedEvent ingestedEvent = new IngestedEvent();
        ingestedEvent.setOrganizationId(TestOrganizations.ORGANIZATION_ID);
        ingestedEvent.setEventId(eventId);
        ingestedEvent.setSourceTeam(sourceTeam);
        ingestedEvent.setTopic(topic);
        ingestedEvent.setEventType("CHALLENGE_COMPLETED");
        ingestedEvent.setProducer("challenges-service");
        ingestedEvent.setOccurredAt(BASE.plusMinutes(minutesAfterBase).minusSeconds(5));
        ingestedEvent.setReceivedAt(BASE.plusMinutes(minutesAfterBase));
        ingestedEvent.setPayload("{\"courseId\":\"C-1\"}");
        return ingestedEvent;
    }

    @Test
@DisplayName("Latest events come newest to oldest and respect the limit")
    void findAllByOrderByReceivedAtDesc_severalEvents_returnsNewestFirstUpToLimit() {
        // GIVEN
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));
        repository.saveAndFlush(event("e-2", COURSES_TEAM, COURSES_TOPIC, 3));
        repository.saveAndFlush(event("e-3", CHALLENGES_TEAM, CHALLENGES_TOPIC, 2));

        // WHEN
        List<IngestedEvent> latest = repository.findAllByOrderByReceivedAtDesc(PageRequest.of(0, 2));

        // THEN
        assertEquals(List.of("e-2", "e-3"), latest.stream().map(IngestedEvent::getEventId).toList());
    }

    @Test
    @DisplayName("The topic filter only returns the events of that team")
    void findBySourceTeamOrderByReceivedAtDesc_otherTeamsPresent_returnsOnlyThatTeam() {
        // GIVEN
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));
        repository.saveAndFlush(event("e-2", COURSES_TEAM, COURSES_TOPIC, 2));
        repository.saveAndFlush(event("e-3", CHALLENGES_TEAM, CHALLENGES_TOPIC, 3));

        // WHEN
        List<IngestedEvent> challenges = repository.findBySourceTeamOrderByReceivedAtDesc(
                CHALLENGES_TEAM, PageRequest.of(0, 50));

        // THEN
        assertEquals(List.of("e-3", "e-1"), challenges.stream().map(IngestedEvent::getEventId).toList());
    }

    @Test
    @DisplayName("The organization filter only returns the events of that organization, newest first")
    void findByOrganizationIdOrderByReceivedAtDesc_otherOrganizationPresent_returnsOnlyItsEvents() {
        // GIVEN
        UUID organizationA = UUID.randomUUID();
        UUID organizationB = UUID.randomUUID();
        repository.saveAndFlush(eventOf(organizationA, "e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));
        repository.saveAndFlush(eventOf(organizationB, "e-2", COURSES_TEAM, COURSES_TOPIC, 2));
        repository.saveAndFlush(eventOf(organizationA, "e-3", COURSES_TEAM, COURSES_TOPIC, 3));

        // WHEN
        List<IngestedEvent> latest = repository.findByOrganizationIdOrderByReceivedAtDesc(
                organizationA, PageRequest.of(0, 50));
        List<IngestedEvent> courses = repository.findByOrganizationIdAndSourceTeamOrderByReceivedAtDesc(
                organizationA, COURSES_TEAM, PageRequest.of(0, 50));

        // THEN
        assertEquals(List.of("e-3", "e-1"), latest.stream().map(IngestedEvent::getEventId).toList());
        assertEquals(List.of("e-3"), courses.stream().map(IngestedEvent::getEventId).toList());
    }

    private IngestedEvent eventOf(UUID organizationId, String eventId, String sourceTeam, String topic,
            int minutesAfterBase) {
        IngestedEvent ingestedEvent = event(eventId, sourceTeam, topic, minutesAfterBase);
        ingestedEvent.setOrganizationId(organizationId);
        return ingestedEvent;
    }

    @Test
@DisplayName("A team that never published returns an empty list")
    void findBySourceTeamOrderByReceivedAtDesc_teamWithoutEvents_returnsEmptyList() {
        // GIVEN
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));

        // WHEN
        List<IngestedEvent> courses = repository.findBySourceTeamOrderByReceivedAtDesc(
                COURSES_TEAM, PageRequest.of(0, 50));

        // THEN
        assertTrue(courses.isEmpty());
    }

    @Test
    @DisplayName("Recent events are counted per team, inclusive at the start of the window")
    void countBySourceTeamReceivedSince_eventsInAndOutOfWindow_countsOnlyRecentPerTeam() {
        // GIVEN: window starts at BASE + 60; e-1 is older, e-2 is exactly at the start
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 59));
        repository.saveAndFlush(event("e-2", CHALLENGES_TEAM, CHALLENGES_TOPIC, 60));
        repository.saveAndFlush(event("e-3", CHALLENGES_TEAM, CHALLENGES_TOPIC, 90));
        repository.saveAndFlush(event("e-4", COURSES_TEAM, COURSES_TOPIC, 100));
        repository.saveAndFlush(event("e-5", "T07", "llm.events", 10));

        // WHEN
        Map<String, Long> counts = repository.countBySourceTeamReceivedSince(BASE.plusMinutes(60)).stream()
                .collect(Collectors.toMap(SourceEventCount::getSourceTeam, SourceEventCount::getEvents));

        // THEN: T07 has no recent event, so it has no row
        assertEquals(Map.of(CHALLENGES_TEAM, 2L, COURSES_TEAM, 1L), counts);
    }

    @Test
    @DisplayName("Without recent events the grouped count is empty")
    void countBySourceTeamReceivedSince_noRecentEvents_returnsEmptyList() {
        // GIVEN
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));

        // WHEN
        List<SourceEventCount> counts = repository.countBySourceTeamReceivedSince(BASE.plusHours(2));

        // THEN
        assertTrue(counts.isEmpty());
    }

    @Test
    @DisplayName("The same eventId is not stored twice from the same topic")
    void saveAndFlush_sameEventIdAndTopic_rejectsDuplicate() {
        // GIVEN
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));

        // WHEN / THEN
        assertThrows(DataIntegrityViolationException.class,
                () -> repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 2)));
    }

    @Test
@DisplayName("The same eventId does enter from another topic: it is another fact")
    void saveAndFlush_sameEventIdOtherTopic_isAccepted() {
        // GIVEN
        repository.saveAndFlush(event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1));

        // WHEN
        repository.saveAndFlush(event("e-1", COURSES_TEAM, COURSES_TOPIC, 2));

        // THEN
        assertEquals(2, repository.count());
    }

    @Test
    @DisplayName("If the recorder leaves receivedAt null, it is stamped on persist")
    void saveAndFlush_withoutReceivedAt_stampsReceptionInstant() {
        // GIVEN
        IngestedEvent ingestedEvent = event("e-1", CHALLENGES_TEAM, CHALLENGES_TOPIC, 1);
        ingestedEvent.setReceivedAt(null);

        // WHEN
        IngestedEvent saved = repository.saveAndFlush(ingestedEvent);

        // THEN
        assertNotNull(saved.getReceivedAt());
    }
}
