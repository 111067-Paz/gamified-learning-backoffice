package ar.edu.utn.frc.tup.p4.reporting.services.audit;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorKind;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditEntityTypes;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecorder;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/** Verifies plain threshold snapshots and authenticated audit identity. */
@Tag("unit")
@DisplayName("Alert threshold auditor")
@ExtendWith(MockitoExtension.class)
class AlertThresholdAuditorTest {

    /** Canonical course identifier. */
    private static final UUID COURSE = UUID.fromString("10000000-0000-4000-8000-000000000001");

    /** Append-only audit boundary. */
    @Mock
    private AuditRecorder recorder;

    /** Subject under test. */
    @InjectMocks
    private AlertThresholdAuditor auditor;

    /** Establishes the organization used by the action's transaction. */
    @BeforeEach
    void setUp() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, COURSE.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    /** Removes the principal between test cases. */
    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    /** Checks the full creation contract. */
    @Test
    @DisplayName("Creation records the full course snapshot and authenticated actor")
    void created_courseThreshold_recordsSnapshot() {
        // GIVEN
        AlertThreshold threshold = threshold(COURSE.toString());
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("admin-id", null,
                        AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
        // WHEN
        auditor.created(threshold);
        // THEN
        AuditRecord record = capturedRecord();
        assertEquals(AuditActions.ALERT_THRESHOLD_CREATED, record.getEventType());
        assertEquals(AuditEntityTypes.ALERT_THRESHOLD, record.getEntityType());
        assertEquals("FAILURE_RATE@" + COURSE, record.getEntityKey());
        assertEquals("FAILURE_RATE", record.getEntityLabel());
        assertEquals(COURSE, record.getCourseId());
        assertEquals(threshold.getOrganizationId(), record.getOrganizationId());
        assertEquals("admin-id", record.getActorId());
        assertEquals("ADMIN", record.getActorRole());
        assertEquals(AuditActorKind.PERSON, record.getActorKind());
        assertNull(record.getActorName());
        assertNull(record.getReason());
        assertNull(record.getOldValue());
        assertEquals(AlertThresholdAuditor.snapshot(threshold), record.getNewValue());
        Map<?, ?> snapshot = (Map<?, ?>) record.getNewValue();
        assertEquals(threshold.getId().toString(), snapshot.get("id"));
        assertEquals("FAILURE_RATE", snapshot.get("indicator"));
        assertEquals(COURSE.toString(), snapshot.get("course_id"));
        assertEquals(BigDecimal.TEN, snapshot.get("min_value"));
        assertNull(snapshot.get("max_value"));
        assertEquals(true, snapshot.get("enabled"));
        assertNull(snapshot.get("duration_minutes"));
    }

    /** Checks nullable global scope. */
    @Test
    @DisplayName("Global creation preserves nullable fields without a UUID key")
    void created_globalThreshold_recordsGlobalKey() {
        // GIVEN
        AlertThreshold threshold = threshold(null);
        // WHEN
        auditor.created(threshold);
        // THEN
        AuditRecord record = capturedRecord();
        assertEquals("FAILURE_RATE", record.getEntityKey());
        assertNull(record.getCourseId());
        assertNull(record.getActorId());
        assertNull(record.getActorRole());
        assertEquals(AuditActorKind.PERSON, record.getActorKind());
    }

    /** Checks independent before and after values. */
    @Test
    @DisplayName("Update keeps the original snapshot and raw non-UUID course")
    void updated_textCourse_recordsIndependentSnapshots() {
        // GIVEN
        AlertThreshold threshold = threshold("CS-101");
        Map<String, Object> before = AlertThresholdAuditor.snapshot(threshold);
        threshold.setMinValue(null);
        threshold.setMaxValue(BigDecimal.ONE);
        // WHEN
        auditor.updated(threshold, before);
        // THEN
        AuditRecord record = capturedRecord();
        assertEquals(AuditActions.ALERT_THRESHOLD_UPDATED, record.getEventType());
        assertEquals("FAILURE_RATE@CS-101", record.getEntityKey());
        assertNull(record.getCourseId());
        assertEquals(BigDecimal.TEN, before.get("min_value"));
        assertEquals(before, record.getOldValue());
        assertEquals(AlertThresholdAuditor.snapshot(threshold), record.getNewValue());
    }

    /** Checks deletion retains the enabled value from before mutation. */
    @Test
    @DisplayName("Deletion records the original state and a deletion marker")
    void deleted_enabledThreshold_recordsOriginalSnapshot() {
        // GIVEN
        AlertThreshold threshold = threshold(null);
        Map<String, Object> before = AlertThresholdAuditor.snapshot(threshold);
        threshold.setEnabled(false);
        // WHEN
        auditor.deleted(threshold, before);
        // THEN
        AuditRecord record = capturedRecord();
        assertEquals(AuditActions.ALERT_THRESHOLD_DELETED, record.getEventType());
        assertEquals(true, ((Map<?, ?>) record.getOldValue()).get("enabled"));
        assertEquals(Map.of("deleted", true), record.getNewValue());
    }

    /** Checks failures are not swallowed. */
    @Test
    @DisplayName("Recorder failure propagates to the calling transaction")
    void created_recorderFailure_propagatesException() {
        // GIVEN
        AlertThreshold threshold = threshold(null);
        IllegalStateException failure = new IllegalStateException("Audit unavailable");
        doThrow(failure).when(recorder).record(any());
        // WHEN
        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> auditor.created(threshold));
        // THEN
        assertSame(failure, exception);
    }

    /** Checks service identity and nullable identifiers are represented safely. */
    @Test
    @DisplayName("Service creation records the service role without inventing an ID")
    void created_servicePrincipal_recordsServiceKind() {
        // GIVEN
        AlertThreshold threshold = threshold(null);
        threshold.setId(null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("service-id", null,
                        AuthorityUtils.createAuthorityList("ROLE_MS")));
        // WHEN
        auditor.created(threshold);
        // THEN
        AuditRecord record = capturedRecord();
        assertEquals("service-id", record.getActorId());
        assertEquals("MS", record.getActorRole());
        assertEquals(AuditActorKind.SERVICE, record.getActorKind());
        assertNull(((Map<?, ?>) record.getNewValue()).get("id"));
    }

    /** Checks scope authorities do not become human roles. */
    @Test
    @DisplayName("Non-role authorities are not stored as an actor role")
    void created_noRoleAuthority_recordsNoRole() {
        // GIVEN
        AlertThreshold threshold = threshold(null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated("admin-id", null,
                        AuthorityUtils.createAuthorityList("backoffice.alerts.write")));
        // WHEN
        auditor.created(threshold);
        // THEN
        assertNull(capturedRecord().getActorRole());
    }

    /** Returns the single audit write.
     * @return captured record
     */
    private AuditRecord capturedRecord() {
        ArgumentCaptor<AuditRecord> captor = ArgumentCaptor.forClass(AuditRecord.class);
        verify(recorder).record(captor.capture());
        return captor.getValue();
    }

    /** Builds a threshold with nullable configurable fields.
     * @param courseId optional raw course
     * @return threshold fixture
     */
    private AlertThreshold threshold(String courseId) {
        AlertThreshold threshold = new AlertThreshold();
        threshold.setId(UUID.randomUUID());
        threshold.setOrganizationId(COURSE);
        threshold.setIndicator(AlertIndicator.FAILURE_RATE);
        threshold.setCourseId(courseId);
        threshold.setMinValue(BigDecimal.TEN);
        threshold.setEnabled(true);
        return threshold;
    }
}
