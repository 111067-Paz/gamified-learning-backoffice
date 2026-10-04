package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@Tag("unit")
class NoOpReportScopeBinderTest {

    @Test
    @DisplayName("bind - any scope is accepted and nothing happens")
    void bind_anyScope_doesNothing() {
        // GIVEN
        ReportScopeBinder binder = new NoOpReportScopeBinder();

        // WHEN / THEN
        assertDoesNotThrow(() -> binder.bind(ReportScope.all()));
        assertDoesNotThrow(() -> binder.bind(ReportScope.ofCourse("c-1")));
    }
}
