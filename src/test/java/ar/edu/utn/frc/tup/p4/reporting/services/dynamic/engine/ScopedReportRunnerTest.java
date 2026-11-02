package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRowDto;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class ScopedReportRunnerTest {

    private static final int MINIMUM_SAMPLE = 5;

    private static final ReportPlan PLAN = new ReportPlan(List.of(ReportMetric.ACTIVE_STUDENTS), List.of(),
            List.of(), new ReportPlan.Period(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 30),
            Instant.parse("2026-09-01T03:00:00Z"), Instant.parse("2026-10-01T03:00:00Z"), ZoneOffset.UTC));

    @Mock
    private ReportScopeGuard scopeGuard;

    @Mock
    private DynamicReportExecutor executor;

    @InjectMocks
    private ScopedReportRunner runner;

    @Test
    @DisplayName("run - allowed caller: resolves the scope first and executes the plan inside it")
    void run_allowedCaller_resolvesScopeThenExecutes() {
        // GIVEN
        ReportScope scope = ReportScope.ofCourse("c-101");
        List<ReportRowDto> rows = List.of(new ReportRowDto());
        when(scopeGuard.resolve("c-101")).thenReturn(scope);
        when(executor.execute(PLAN, scope, MINIMUM_SAMPLE)).thenReturn(rows);

        // WHEN
        List<ReportRowDto> result = runner.run(PLAN, "c-101", MINIMUM_SAMPLE);

        // THEN
        assertSame(rows, result);
        InOrder order = inOrder(scopeGuard, executor);
        order.verify(scopeGuard).resolve("c-101");
        order.verify(executor).execute(PLAN, scope, MINIMUM_SAMPLE);
    }

    @Test
    @DisplayName("run - denied caller: the 403 goes out and nothing is read")
    void run_deniedCaller_readsNothing() {
        // GIVEN
        when(scopeGuard.resolve("c-999")).thenThrow(new AccessDeniedException("denied"));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> runner.run(PLAN, "c-999", MINIMUM_SAMPLE));
        verifyNoInteractions(executor);
    }

    @Test
    @DisplayName("run - is a read-only transaction: the shared resolver needs one to apply the scope")
    void run_declaration_isReadOnlyTransaction() throws NoSuchMethodException {
        // GIVEN / WHEN
        Transactional transactional = ScopedReportRunner.class
                .getMethod("run", ReportPlan.class, String.class, int.class).getAnnotation(Transactional.class);

        // THEN
        assertNotNull(transactional);
        assertTrue(transactional.readOnly());
    }
}
