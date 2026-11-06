package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertQueryDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import io.swagger.v3.oas.annotations.Operation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins what the OpenAPI document says about the lists of alerts that have a paged version (#381, #382): the
 * unpaginated threshold list is deprecated and points to its replacement, its paged route is not, and the
 * manual list stays as it was.
 */
@Tag("unit")
@DisplayName("OpenAPI of the alert lists")
class AlertListOpenApiTest {

    private static Operation operationOf(final Class<?> controller, final String method,
                                         final Class<?>... parameters) throws NoSuchMethodException {
        final Method handler = controller.getMethod(method, parameters);
        return handler.getAnnotation(Operation.class);
    }

    @Test
    @DisplayName("GET /reports/alerts is deprecated and names the paged routes that replace it")
    void getAlerts_isDeprecatedAndPointsToThePagedRoutes() throws NoSuchMethodException {
        // GIVEN / WHEN
        final Operation operation = operationOf(AlertController.class, "getAlerts", AlertStatus.class,
                String.class);

        // THEN
        assertThat(operation.deprecated()).isTrue();
        assertThat(operation.description()).contains("/reports/alerts/paged", "/reports/alerts/page");
    }

    @Test
    @DisplayName("GET /reports/alerts/paged is not deprecated: it is the replacement")
    void getAlertsPage_isNotDeprecated() throws NoSuchMethodException {
        // GIVEN / WHEN
        final Operation operation = operationOf(AlertController.class, "getAlertsPage", AlertQueryDto.class);

        // THEN
        assertThat(operation.deprecated()).isFalse();
    }

    @Test
    @DisplayName("GET /reports/alerts/manual is not deprecated and points to its paged history")
    void getManualAlerts_isNotDeprecatedAndPointsToThePagedHistory() throws NoSuchMethodException {
        // GIVEN / WHEN
        final Operation operation = operationOf(ManualAlertController.class, "getManualAlerts", String.class);

        // THEN
        assertThat(operation.deprecated()).isFalse();
        assertThat(operation.description()).contains("/reports/alerts/manual/page");
    }
}
