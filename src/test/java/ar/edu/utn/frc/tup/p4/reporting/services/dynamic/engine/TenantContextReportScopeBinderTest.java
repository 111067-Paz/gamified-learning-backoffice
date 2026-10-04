package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class TenantContextReportScopeBinderTest {

    @Mock
    private TenantContext tenantContext;

    @InjectMocks
    private TenantContextReportScopeBinder binder;

    @Test
    @DisplayName("bind - course and platform scopes: applied as they are to the tenant context")
    void bind_anyScope_appliesItToTheTenantContext() {
        // GIVEN
        ReportScope course = ReportScope.ofCourse("c-101");
        ReportScope platform = ReportScope.all();

        // WHEN
        binder.bind(course);
        binder.bind(platform);

        // THEN
        verify(tenantContext).apply(course);
        verify(tenantContext).apply(platform);
    }

    @Test
    @DisplayName("bind - no active transaction: the failure of the tenant context is not swallowed")
    void bind_tenantContextFails_propagates() {
        // GIVEN
        ReportScope scope = ReportScope.ofCourse("c-101");
        doThrow(new IllegalStateException("no transaction")).when(tenantContext).apply(scope);

        // WHEN / THEN
        assertThrows(IllegalStateException.class, () -> binder.bind(scope));
    }
}
