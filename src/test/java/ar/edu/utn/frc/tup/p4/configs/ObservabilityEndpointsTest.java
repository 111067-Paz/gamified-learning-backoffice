package ar.edu.utn.frc.tup.p4.configs;

import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks the actuator exposure required by the API Gateway contract (v3):
 * health, info and prometheus, with health details hidden. The test resources
 * replace the main properties, so the contract values are declared here.
 */
@SpringBootTest
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@TestPropertySource(properties = {
    "management.endpoints.web.exposure.include=health,info,prometheus",
    "management.endpoint.health.show-details=never",
    "management.endpoint.health.probes.enabled=true"
})
@DisplayName("Integration tests for the actuator endpoints of the Gateway contract")
class ObservabilityEndpointsTest {

    /** Identity header set by the Gateway for a person. */
    private static final String PRINCIPAL_TYPE = "X-Principal-Type";

    /** Roles header set by the Gateway for a person. */
    private static final String USER_ROLES = "X-User-Roles";

    /** User header set by the Gateway for a person. */
    private static final String USER_ID = "X-User-Id";

    /** MockMvc over the full web application context. */
    private final MockMvc mockMvc;

    /** Application context, used to probe the Tracer bean registered by the tracing autoconfig. */
    private final ApplicationContext applicationContext;

    /**
     * Builds MockMvc from the web context received by constructor.
     * @param webApplicationContext the application context under test
     */
    ObservabilityEndpointsTest(WebApplicationContext webApplicationContext) {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        this.applicationContext = webApplicationContext;
    }

    @Test
    @DisplayName("The prometheus endpoint publishes JVM metrics for the platform scraper")
    void prometheus_whenExposed_returnsPrometheusMetrics() throws Exception {
        // GIVEN / WHEN / THEN
        mockMvc.perform(get("/actuator/prometheus")
                        .header(PRINCIPAL_TYPE, "user")
                        .header(USER_ID, "ccf4e4fa-2a1f-5a29-baa9-e869b7e8cb4f")
                        .header(USER_ROLES, "ADMIN"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used_bytes")));
    }

    @Test
    @DisplayName("Health answers without exposing component details")
    void health_withDetailsNever_hidesComponents() throws Exception {
        // GIVEN / WHEN / THEN
        mockMvc.perform(get("/actuator/health"))
                .andExpect(content().string(containsString("\"status\"")))
                .andExpect(content().string(not(containsString("\"components\""))));
    }

    @Test
    @DisplayName("The readiness probe is available for Eureka health checks")
    void readinessProbe_whenProbesEnabled_isAvailable() throws Exception {
        // GIVEN / WHEN / THEN
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(content().string(containsString("\"status\"")));
    }

    @Test
    @DisplayName("Exactly one Tracer bean is registered so traceId/spanId are not silently empty")
    void tracerBean_withOtelBridgeAndAutoconfig_isRegisteredExactlyOnce() {
        // GIVEN / WHEN
        String[] tracerBeanNames = applicationContext.getBeanNamesForType(Tracer.class);

        // THEN
        assertEquals(1, tracerBeanNames.length,
                "spring-boot-micrometer-tracing-opentelemetry and spring-boot-opentelemetry "
                        + "must be on the classpath next to the bridge, or no Tracer bean is created");
    }
}
