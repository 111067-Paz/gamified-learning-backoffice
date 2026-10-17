package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertNotificationRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeResultDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualNoticeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AlertNotificationDispatcher}.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for AlertNotificationDispatcher")
class AlertNotificationDispatcherTest {

    private static final String COURSE_ID = "CS-101";

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    @Mock
    private ManualNoticeService manualNoticeService;

    private AlertNotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new AlertNotificationDispatcher(
                cohortSummaryQuery,
                Optional.of(manualNoticeService)
        );
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("dispatchAlertNotifications: no students to notify throws BAD_REQUEST")
    void dispatchAlertNotifications_noStudents_throwsBadRequestException() {
        // GIVEN
        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setCourseId(COURSE_ID);
        alert.setIndicator(AlertIndicator.HIGH_RISK_STUDENTS_RATE);

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of());

        // WHEN
        final Executable action = () -> dispatcher.dispatchAlertNotifications(alert, null);

        // THEN
        final ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verify(manualNoticeService, never()).notify(any(), any(), any());
    }

    @Test
    @DisplayName("dispatchAlertNotifications: explicit student IDs dispatches notices")
    void dispatchAlertNotifications_explicitStudentIds_dispatchesNotices() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setCourseId(COURSE_ID);

        final UUID s1 = UUID.randomUUID();
        final UUID s2 = UUID.randomUUID();
        final AlertNotificationRequestDto request = AlertNotificationRequestDto.builder()
                .studentIds(List.of(s1, s2))
                .reason("Riesgo detectado")
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("prof_carballo", "pass")
        );

        when(manualNoticeService.notify(any(ManualNoticeRequestDto.class), any(String.class), any(String.class)))
                .thenReturn(ManualNoticeResultDto.builder().noticeId(UUID.randomUUID()).build());

        // WHEN
        final int count = dispatcher.dispatchAlertNotifications(alert, request);

        // THEN
        assertEquals(2, count);
        assertNotNull(alert.getNotifiedAt());
        assertEquals("prof_carballo", alert.getNotifiedBy());
        verify(manualNoticeService, times(2)).notify(any(ManualNoticeRequestDto.class), any(String.class), eq("prof_carballo"));
    }

    @Test
    @DisplayName("dispatchAlertNotifications: without explicit students resolves RED risk students")
    void dispatchAlertNotifications_cohortHighRisk_dispatchesNotices() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setCourseId(COURSE_ID);
        alert.setIndicator(AlertIndicator.HIGH_RISK_STUDENTS_RATE);
        alert.setDetails("High risk rate exceeded");

        final UUID studentId = UUID.randomUUID();
        final StudentActivitySummaryDto summary = StudentActivitySummaryDto.builder()
                .studentId(studentId.toString())
                .riskLevel(RiskLevel.RED)
                .build();

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of(summary));
        when(manualNoticeService.notify(any(), any(), any()))
                .thenReturn(ManualNoticeResultDto.builder().noticeId(UUID.randomUUID()).build());

        // WHEN
        final int count = dispatcher.dispatchAlertNotifications(alert, null);

        // THEN
        assertEquals(1, count);
        assertEquals("system", alert.getNotifiedBy());
        verify(manualNoticeService).notify(
                any(ManualNoticeRequestDto.class),
                eq("alert-" + alertId + "-student-" + studentId),
                eq("system")
        );
    }

    @Test
    @DisplayName("dispatchAlertNotifications: FAILURE_RATE resolves students with failed challenges")
    void dispatchAlertNotifications_failureRate_dispatchesNotices() {
        // GIVEN
        final UUID alertId = UUID.randomUUID();
        final Alert alert = new Alert();
        alert.setId(alertId);
        alert.setCourseId(COURSE_ID);
        alert.setIndicator(AlertIndicator.FAILURE_RATE);

        final UUID studentId = UUID.randomUUID();
        final StudentActivitySummaryDto summary = StudentActivitySummaryDto.builder()
                .studentId(studentId.toString())
                .challengesFailed(3)
                .riskLevel(RiskLevel.GREEN)
                .build();

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of(summary));
        when(manualNoticeService.notify(any(), any(), any()))
                .thenReturn(ManualNoticeResultDto.builder().noticeId(UUID.randomUUID()).build());

        // WHEN
        final int count = dispatcher.dispatchAlertNotifications(alert, null);

        // THEN
        assertEquals(1, count);
        verify(manualNoticeService).notify(
                any(ManualNoticeRequestDto.class),
                eq("alert-" + alertId + "-student-" + studentId),
                eq("system")
        );
    }

    @Test
    @DisplayName("dispatchAlertNotifications: invalid student UUID string in cohort is ignored")
    void dispatchAlertNotifications_invalidUuidInCohort_ignoredGracefully() {
        // GIVEN
        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setCourseId(COURSE_ID);
        alert.setIndicator(AlertIndicator.HIGH_RISK_STUDENTS_RATE);

        final StudentActivitySummaryDto invalidSummary = StudentActivitySummaryDto.builder()
                .studentId("not-a-valid-uuid")
                .riskLevel(RiskLevel.RED)
                .build();

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of(invalidSummary));

        // WHEN
        final Executable action = () -> dispatcher.dispatchAlertNotifications(alert, null);

        // THEN
        final ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("dispatchAlertNotifications: empty ManualNoticeService records timestamp without failing")
    void dispatchAlertNotifications_emptyManualNoticeService_updatesAlertWithoutFailing() {
        // GIVEN
        final AlertNotificationDispatcher dispatcherNoService = new AlertNotificationDispatcher(
                cohortSummaryQuery,
                Optional.empty()
        );

        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setCourseId(COURSE_ID);

        final UUID studentId = UUID.randomUUID();
        final AlertNotificationRequestDto request = AlertNotificationRequestDto.builder()
                .studentIds(List.of(studentId))
                .build();

        // WHEN
        final int count = dispatcherNoService.dispatchAlertNotifications(alert, request);

        // THEN
        assertEquals(1, count);
        assertNotNull(alert.getNotifiedAt());
        assertEquals("system", alert.getNotifiedBy());
    }

    @Test
    @DisplayName("dispatchAlertNotifications: reason longer than 500 chars is truncated")
    void dispatchAlertNotifications_longReason_truncatedCleanly() {
        // GIVEN
        final Alert alert = new Alert();
        alert.setId(UUID.randomUUID());
        alert.setCourseId(COURSE_ID);

        final UUID studentId = UUID.randomUUID();
        final String longReason = "A".repeat(600);
        final AlertNotificationRequestDto request = AlertNotificationRequestDto.builder()
                .studentIds(List.of(studentId))
                .reason(longReason)
                .build();

        when(manualNoticeService.notify(any(), any(), any()))
                .thenReturn(ManualNoticeResultDto.builder().noticeId(UUID.randomUUID()).build());

        // WHEN
        dispatcher.dispatchAlertNotifications(alert, request);

        // THEN
        final ArgumentCaptor<ManualNoticeRequestDto> captor = ArgumentCaptor.forClass(ManualNoticeRequestDto.class);
        verify(manualNoticeService).notify(captor.capture(), any(String.class), any(String.class));
        assertEquals(500, captor.getValue().getReason().length());
    }
}
