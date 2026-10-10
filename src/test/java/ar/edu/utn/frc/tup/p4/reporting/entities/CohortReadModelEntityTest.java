package ar.edu.utn.frc.tup.p4.reporting.entities;

import ar.edu.utn.frc.tup.p4.reporting.dtos.CohortRosterDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CohortReadModelEntityTest {

    private static final String COURSE_ID = "course-1";
    private static final String STUDENT_ID = "student-1";
    private static final OffsetDateTime NOW = OffsetDateTime.of(2026, 10, 1, 10, 0, 0, 0, ZoneOffset.UTC);

    @Test
    @DisplayName("CohortStudentId - equals and hashCode work correctly")
    void cohortStudentId_equalsAndHashCode() {
        // GIVEN
        CohortStudentId id1 = new CohortStudentId(COURSE_ID, STUDENT_ID);
        CohortStudentId id2 = new CohortStudentId(COURSE_ID, STUDENT_ID);
        CohortStudentId id3 = new CohortStudentId(COURSE_ID, "student-2");
        CohortStudentId id4 = new CohortStudentId();
        id4.setCourseId(COURSE_ID);
        id4.setStudentId(STUDENT_ID);

        // THEN
        assertEquals(id1, id2);
        assertEquals(id1, id4);
        assertEquals(id1.hashCode(), id2.hashCode());
        assertNotEquals(id1, id3);
        assertNotEquals(id1, null);
        assertNotEquals(id1, "some-string");
        assertEquals(COURSE_ID, id1.getCourseId());
        assertEquals(STUDENT_ID, id1.getStudentId());
    }

    @Test
    @DisplayName("CohortRoster - getters, setters and prePersist default behavior")
    void cohortRoster_gettersSettersAndPrePersist() {
        // GIVEN
        CohortRoster roster = new CohortRoster();
        roster.setCourseId(COURSE_ID);
        roster.setStudentId(STUDENT_ID);

        // WHEN
        roster.prePersist();

        // THEN
        assertEquals(COURSE_ID, roster.getCourseId());
        assertEquals(STUDENT_ID, roster.getStudentId());
        assertNotNull(roster.getEnrolledAt());
        assertEquals("T02_SYNC", roster.getSource());

        CohortRoster customRoster = new CohortRoster(COURSE_ID, STUDENT_ID, NOW, "CUSTOM_SOURCE");
        assertEquals(NOW, customRoster.getEnrolledAt());
        assertEquals("CUSTOM_SOURCE", customRoster.getSource());
    }

    @Test
    @DisplayName("CohortRoster - prePersist defaults a blank source and keeps an explicit one")
    void cohortRoster_prePersist_sourceBranches() {
        // GIVEN
        CohortRoster blankSource = new CohortRoster(COURSE_ID, STUDENT_ID, NOW, "   ");
        CohortRoster explicitSource = new CohortRoster(COURSE_ID, STUDENT_ID, NOW, "T02_SYNC");

        // WHEN
        blankSource.prePersist();
        explicitSource.prePersist();

        // THEN
        assertEquals("T02_SYNC", blankSource.getSource());
        assertEquals(NOW, blankSource.getEnrolledAt());
        assertEquals("T02_SYNC", explicitSource.getSource());
        assertEquals(NOW, explicitSource.getEnrolledAt());
    }

    @Test
    @DisplayName("StudentActivitySummary - getters, setters and prePersist default behavior")
    void studentActivitySummary_gettersSettersAndPrePersist() {
        // GIVEN
        StudentActivitySummary summary = new StudentActivitySummary();
        summary.setCourseId(COURSE_ID);
        summary.setStudentId(STUDENT_ID);
        summary.setAttempts(null);
        summary.setPassed(null);
        summary.setFailed(null);
        summary.setLivesExhausted(null);
        summary.setRiskLevel(null);

        // WHEN
        summary.prePersist();

        // THEN
        assertEquals(COURSE_ID, summary.getCourseId());
        assertEquals(STUDENT_ID, summary.getStudentId());
        assertEquals(0, summary.getAttempts());
        assertEquals(0, summary.getPassed());
        assertEquals(0, summary.getFailed());
        assertEquals(0, summary.getLivesExhausted());
        assertEquals(RiskLevel.GREEN, summary.getRiskLevel());
        assertNotNull(summary.getRiskComputedAt());
        assertNull(summary.getLastActivityAt());
        assertNull(summary.getRiskFactors());
        assertNull(summary.getPreviousRiskLevel());

        // Full constructor
        StudentActivitySummary full = new StudentActivitySummary(
                COURSE_ID, STUDENT_ID, NOW, 5, 4, 1, 4, 1, 1, RiskLevel.YELLOW, "FAILURE_RATE", NOW, RiskLevel.GREEN
        );
        assertEquals(5, full.getAttempts());
        assertEquals(4, full.getPassed());
        assertEquals(1, full.getFailed());
        assertEquals(1, full.getLivesExhausted());
        assertEquals(RiskLevel.YELLOW, full.getRiskLevel());
        assertEquals("FAILURE_RATE", full.getRiskFactors());
        assertEquals(RiskLevel.GREEN, full.getPreviousRiskLevel());
    }

    @Test
    @DisplayName("RiskLevel enum - values check")
    void riskLevel_values() {
        assertEquals(3, RiskLevel.values().length);
        assertEquals(RiskLevel.GREEN, RiskLevel.valueOf("GREEN"));
        assertEquals(RiskLevel.YELLOW, RiskLevel.valueOf("YELLOW"));
        assertEquals(RiskLevel.RED, RiskLevel.valueOf("RED"));
    }

    @Test
    @DisplayName("DTOs - Builder and getters/setters check")
    void dtos_builderAndGetters() {
        CohortRosterDto rosterDto = CohortRosterDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .enrolledAt(NOW)
                .source("T02_SYNC")
                .build();

        assertEquals(COURSE_ID, rosterDto.getCourseId());
        assertEquals(STUDENT_ID, rosterDto.getStudentId());
        assertEquals(NOW, rosterDto.getEnrolledAt());
        assertEquals("T02_SYNC", rosterDto.getSource());

        StudentActivitySummaryDto summaryDto = StudentActivitySummaryDto.builder()
                .courseId(COURSE_ID)
                .studentId(STUDENT_ID)
                .lastActivityAt(NOW)
                .attempts(10)
                .passed(8)
                .failed(2)
                .livesExhausted(0)
                .riskLevel(RiskLevel.GREEN)
                .riskFactors(null)
                .riskComputedAt(NOW)
                .previousRiskLevel(null)
                .build();

        assertEquals(COURSE_ID, summaryDto.getCourseId());
        assertEquals(10, summaryDto.getAttempts());
        assertEquals(8, summaryDto.getPassed());
        assertEquals(2, summaryDto.getFailed());
        assertEquals(RiskLevel.GREEN, summaryDto.getRiskLevel());
    }
}
