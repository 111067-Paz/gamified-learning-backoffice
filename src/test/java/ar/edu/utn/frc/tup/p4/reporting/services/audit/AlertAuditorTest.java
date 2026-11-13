package ar.edu.utn.frc.tup.p4.reporting.services.audit;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorKind;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditCorrelationResolver;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecord;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditRecorder;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Verifies plain snapshots and trusted identity for alert administration. */
@Tag("unit")
@DisplayName("Alert audit records")
@ExtendWith(MockitoExtension.class)
class AlertAuditorTest {

    /** Stable resource identifier with a readable audit prefix. */
    private static final UUID ALERT_ID = UUID.fromString("abcdef12-0000-0000-0000-000000000001");
    /** Canonical course identifier. */
    private static final UUID COURSE_ID = UUID.fromString("12345678-0000-0000-0000-000000000002");
    /** Recorder participating in the caller transaction. */
    @Mock
    private AuditRecorder recorder;
    /** Trusted correlation resolver. */
    @Mock
    private AuditCorrelationResolver correlationResolver;
    /** Component under test. */
    @InjectMocks
    private AlertAuditor auditor;
    /** Request carrying trusted organization and principal context. */
    private MockHttpServletRequest request;

    /** Installs a trusted organization and an administrator principal. */
    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "admin-id", null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
    }

    /** Prevents thread-local context leaking into other tests. */
    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    /** Verifies the resolution contract, including status before mutation. */
    @Test
    @DisplayName("Resolution records the original status and current metric")
    void resolved_activeAlert_recordsPlainSnapshots() {
        // GIVEN
        Alert alert = alert(COURSE_ID.toString());
        alert.setStatus(AlertStatus.RESOLVED);
        when(correlationResolver.current()).thenReturn("request-1");
        // WHEN
        auditor.resolved(alert, AlertStatus.ACTIVE);
        // THEN
        AuditRecord record = recorded();
        assertEquals("ALERT_RESOLVED", record.getEventType());
        assertEquals("ALERT", record.getEntityType());
        assertEquals("ALERT-ABCDEF12", record.getEntityKey());
        assertEquals("FAILURE_RATE", record.getEntityLabel());
        assertEquals(TestOrganizations.ORGANIZATION_ID, record.getOrganizationId());
        assertEquals(COURSE_ID, record.getCourseId());
        assertEquals("admin-id", record.getActorId());
        assertEquals("ADMIN", record.getActorRole());
        assertEquals(AuditActorKind.PERSON, record.getActorKind());
        assertNull(record.getActorName());
        assertEquals("request-1", record.getCorrelationId());
        assertEquals(Map.of("alert_id", ALERT_ID.toString(), "status", "ACTIVE",
                "current_value", BigDecimal.TEN), record.getOldValue());
        assertEquals(Map.of("status", "RESOLVED"), record.getNewValue());
    }

    /** Verifies the deletion contract and explicit service identity. */
    @Test
    @DisplayName("Deletion records the prior lifecycle and service principal")
    void deleted_servicePrincipal_recordsDeletionSnapshot() {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "service");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "service-id", null, List.of(new SimpleGrantedAuthority("ROLE_MS"))));
        // WHEN
        auditor.deleted(alert(COURSE_ID.toString()));
        // THEN
        AuditRecord record = recorded();
        assertEquals("ALERT_DELETED", record.getEventType());
        assertEquals("ALERT", record.getEntityType());
        assertEquals("ALERT-ABCDEF12", record.getEntityKey());
        assertEquals("FAILURE_RATE", record.getEntityLabel());
        assertEquals(COURSE_ID, record.getCourseId());
        assertEquals("service-id", record.getActorId());
        assertEquals("MS", record.getActorRole());
        assertEquals(AuditActorKind.SERVICE, record.getActorKind());
        assertEquals(Map.of("alert_id", ALERT_ID.toString(), "status", "ACTIVE",
                "indicator", "FAILURE_RATE", "course_id", COURSE_ID.toString()), record.getOldValue());
        assertEquals(Map.of("deleted", true), record.getNewValue());
    }

    /** Preserves legacy course identifiers without inventing UUIDs. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"CS-101", " "})
    @DisplayName("Deletion preserves optional course text in its snapshot")
    void deleted_nonUuidCourse_keepsRawCourse(String courseId) {
        // GIVEN
        Alert alert = alert(courseId);
        // WHEN
        auditor.deleted(alert);
        // THEN
        AuditRecord record = recorded();
        assertNull(record.getCourseId());
        assertEquals(courseId, ((Map<?, ?>) record.getOldValue()).get("course_id"));
    }

    /** Does not invent a person when trusted authentication is unavailable. */
    @Test
    @DisplayName("Missing authentication does not fabricate a person")
    void deleted_missingAuthentication_recordsSystemOrigin() {
        // GIVEN
        SecurityContextHolder.clearContext();
        // WHEN
        auditor.deleted(alert(null));
        // THEN
        AuditRecord record = recorded();
        assertNull(record.getActorId());
        assertNull(record.getActorRole());
        assertEquals(AuditActorKind.SYSTEM, record.getActorKind());
    }

    /** Service principals need not carry a role authority. */
    @Test
    @DisplayName("A scope-only service remains a service without an actor role")
    void deleted_scopeOnlyService_recordsServiceOrigin() {
        // GIVEN
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "service");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "service-id", null, List.of(new SimpleGrantedAuthority("SCOPE_READ_PARAMS"))));
        // WHEN
        auditor.deleted(alert(null));
        // THEN
        AuditRecord record = recorded();
        assertEquals(AuditActorKind.SERVICE, record.getActorKind());
        assertNull(record.getActorRole());
    }

    /** Failures must reach the local transaction rather than being swallowed. */
    @Test
    @DisplayName("Recorder failure propagates for transactional rollback")
    void deleted_recorderFailure_propagatesException() {
        // GIVEN
        IllegalStateException failure = new IllegalStateException("Audit storage unavailable");
        doThrow(failure).when(recorder).record(any(AuditRecord.class));
        // WHEN
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> auditor.deleted(alert(null)));
        // THEN
        assertEquals(failure, thrown);
    }

    /** Missing organization fails closed before writing. */
    @Test
    @DisplayName("Missing organization prevents audit persistence")
    void deleted_missingOrganization_rejectsWrite() {
        // GIVEN
        RequestContextHolder.resetRequestAttributes();
        // WHEN
        assertThrows(ResponseStatusException.class,
                () -> auditor.deleted(alert(null)));
        // THEN
        verifyNoInteractions(recorder);
    }

    /** Creates an alert with no relationships or personal details.
     * @param courseId optional reporting identifier
     * @return alert snapshot source
     */
    private Alert alert(String courseId) {
        Alert alert = new Alert();
        alert.setId(ALERT_ID);
        alert.setOrganizationId(TestOrganizations.ORGANIZATION_ID);
        alert.setIndicator(AlertIndicator.FAILURE_RATE);
        alert.setStatus(AlertStatus.ACTIVE);
        alert.setCurrentValue(BigDecimal.TEN);
        alert.setCourseId(courseId);
        return alert;
    }

    /** Captures the single write to the shared recorder.
     * @return recorded contract
     */
    private AuditRecord recorded() {
        ArgumentCaptor<AuditRecord> captor = ArgumentCaptor.forClass(AuditRecord.class);
        verify(recorder).record(captor.capture());
        return captor.getValue();
    }
}
