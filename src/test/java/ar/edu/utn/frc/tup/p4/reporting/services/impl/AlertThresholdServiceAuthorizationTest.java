package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertThresholdRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.services.access.impl.ReportScopeResolverImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Authorization of the HU14 threshold administration below the HTTP layer
 * (14-T4, BDD scenario 3 without MockMvc): the service resolves the scope
 * with the real ReportScopeResolverImpl before any query, so only an ADMIN
 * reaches the repository. Only the T02 membership and the database scope
 * are mocks.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("HU14 threshold administration authorization in the service (14-T4)")
class AlertThresholdServiceAuthorizationTest {

    private static final String COURSE = "CURS-AUTH";

    @Mock
    private AlertThresholdRepository alertThresholdRepository;

    @Mock
    private AlertRepository alertRepository;

    @Mock
    private TeacherMembershipPort teacherMembershipPort;

    @Mock
    private TenantContext tenantContext;

    private AlertThresholdServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AlertThresholdServiceImpl(alertThresholdRepository, alertRepository,
                new ReportScopeResolverImpl(teacherMembershipPort, tenantContext), new ModelMapper(),
                new AlertThresholdValidator());
        // A professor of the course: even then, the administration is ADMIN only.
        lenient().when(teacherMembershipPort.isMember(COURSE, "usr-professor")).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("A professor of the course cannot create a threshold, and nothing is read or written")
    void createThreshold_professorOfTheCourse_isDeniedBeforeAnyQuery() {
        // GIVEN
        authenticateAs("usr-professor", "ROLE_PROFESSOR");
        AlertThresholdRequestDto request = request();

        // WHEN
        Executable create = () -> service.createThreshold(request);

        // THEN
        assertThrows(AccessDeniedException.class, create);
        verifyNoInteractions(alertThresholdRepository, alertRepository, tenantContext);
    }

    @Test
    @DisplayName("A student cannot list, read, edit or delete thresholds")
    void thresholdAdministration_student_isDeniedBeforeAnyQuery() {
        // GIVEN
        authenticateAs("usr-student", "ROLE_STUDENT");
        UUID id = UUID.randomUUID();
        AlertThresholdRequestDto request = request();

        // WHEN
        List<Executable> operations = List.of(
                () -> service.getThresholds(COURSE),
                () -> service.getThresholdById(id),
                () -> service.updateThreshold(id, request),
                () -> service.deleteThreshold(id));

        // THEN
        for (Executable operation : operations) {
            assertThrows(AccessDeniedException.class, operation);
        }
        verifyNoInteractions(alertThresholdRepository, alertRepository, tenantContext);
    }

    @Test
    @DisplayName("Without an authenticated caller every operation is denied")
    void createThreshold_noCaller_isDenied() {
        // GIVEN
        AlertThresholdRequestDto request = request();

        // WHEN
        Executable create = () -> service.createThreshold(request);

        // THEN
        assertThrows(AccessDeniedException.class, create);
        verifyNoInteractions(alertThresholdRepository, alertRepository, tenantContext);
    }

    @Test
    @DisplayName("An ADMIN gets the platform scope applied and reaches the repository")
    void createThreshold_admin_appliesThePlatformScopeAndSaves() {
        // GIVEN
        authenticateAs("usr-admin", "ROLE_ADMIN");
        when(alertThresholdRepository.findByIndicatorAndCourseIdAndDeletedAtIsNull(AlertIndicator.FAILURE_RATE,
                COURSE)).thenReturn(Optional.empty());
        when(alertThresholdRepository.saveAndFlush(any(AlertThreshold.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        service.createThreshold(request());

        // THEN
        verify(tenantContext).apply(ReportScope.all());
        verify(alertThresholdRepository).saveAndFlush(any(AlertThreshold.class));
    }

    private static void authenticateAs(String userId, String authority) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                userId, null, List.of(new SimpleGrantedAuthority(authority))));
    }

    private static AlertThresholdRequestDto request() {
        return AlertThresholdRequestDto.builder()
                .indicator(AlertIndicator.FAILURE_RATE)
                .courseId(COURSE)
                .minValue(BigDecimal.ZERO)
                .maxValue(new BigDecimal("30"))
                .build();
    }
}
