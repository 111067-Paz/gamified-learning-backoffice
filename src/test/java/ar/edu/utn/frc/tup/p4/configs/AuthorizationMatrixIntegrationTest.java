package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.administration.controllers.ParameterController;
import ar.edu.utn.frc.tup.p4.administration.controllers.audit.AdministrativeAuditController;
import ar.edu.utn.frc.tup.p4.administration.services.GlobalParameterService;
import ar.edu.utn.frc.tup.p4.administration.services.IdentityAuditClient;
import ar.edu.utn.frc.tup.p4.reporting.controllers.IngestionReportController;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestedEventQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.IngestionStatsQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.WebApplicationContext;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Authorization matrix of the Backoffice (S2 2.4): every current endpoint
 * against every principal the API Gateway v3 can send. Requests go through
 * the real filter, SecurityConfig and ErrorApi handlers; only the services
 * behind the controllers are mocked. LLM endpoints join when they merge.
 */
@SpringBootTest
class AuthorizationMatrixIntegrationTest {

    // Columns of the matrix, in the order the expected statuses are listed.
    enum Principal {
        ADMIN, GESTOR, PROFESSOR, STUDENT,
        SERVICE_WITH_MS_AND_SCOPE, SERVICE_WITH_SCOPE_WITHOUT_MS, SERVICE_WITH_MS_WITHOUT_SCOPE,
        ANONYMOUS;

        /** Adds the identity headers the Gateway injects for this principal. */
        MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder request) {
            return switch (this) {
                case ADMIN, GESTOR, PROFESSOR, STUDENT -> request
                        .header("X-Principal-Type", "user")
                        .header("X-User-Id", "usr-" + name().toLowerCase())
                        .header("X-User-Roles", name());
                case SERVICE_WITH_MS_AND_SCOPE -> service(request, "MS,READ_PARAMS");
                case SERVICE_WITH_SCOPE_WITHOUT_MS -> service(request, "READ_PARAMS");
                case SERVICE_WITH_MS_WITHOUT_SCOPE -> service(request, "MS");
                case ANONYMOUS -> request;
            };
        }

        private static MockHttpServletRequestBuilder service(MockHttpServletRequestBuilder request, String scopes) {
            return request
                    .header("X-Principal-Type", "service")
                    .header("X-Service-Id", "challenge-service")
                    .header("X-Service-Scopes", scopes);
        }
    }

    // Rows of the matrix. Expected statuses follow the Principal order:
    // ADMIN, GESTOR, PROFESSOR, STUDENT, MS+scope, scope without MS,
    // MS without scope, anonymous. GESTOR has no Backoffice permission yet.
    // PUT by a service answers 400, not 403: ParameterController (S1) needs
    // the X-User-Id header before @PreAuthorize runs, and a service token
    // carries none. It is still rejected and the service is never called.
    enum Endpoint {
        PARAMETERS_LIST(HttpMethod.GET, ParameterController.class, "",
                200, 403, 200, 403, 200, 403, 403, 401),
        PARAMETER_BY_KEY(HttpMethod.GET, ParameterController.class, "/PAR-13",
                200, 403, 200, 403, 200, 403, 403, 401),
        PARAMETER_UPDATE(HttpMethod.PUT, ParameterController.class, "/PAR-13",
                200, 403, 403, 403, 400, 400, 400, 401),
        AUDIT_LIST(HttpMethod.GET, AdministrativeAuditController.class, "",
                200, 403, 403, 403, 403, 403, 403, 401),
        REPORTS_FRESHNESS(HttpMethod.GET, IngestionReportController.class, "/health/freshness",
                200, 403, 403, 403, 403, 403, 403, 401),
        REPORTS_INGESTED_EVENTS(HttpMethod.GET, IngestionReportController.class, "/ingestion/events",
                200, 403, 403, 403, 403, 403, 403, 401),
        PING(HttpMethod.GET, null, "/ping",
                200, 200, 200, 200, 200, 200, 200, 200);

        private final HttpMethod method;
        private final Class<?> controller;
        private final String suffix;
        private final int[] expected;

        Endpoint(HttpMethod method, Class<?> controller, String suffix, int... expected) {
            this.method = method;
            this.controller = controller;
            this.suffix = suffix;
            this.expected = expected;
        }

        int expectedFor(Principal principal) {
            return expected[principal.ordinal()];
        }
    }

    private static final String UPDATE_BODY =
            "{\"value\": 4, \"reason\": \"Adjusted after teacher feedback\"}";

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private Environment environment;

    @MockitoBean
    private GlobalParameterService parameterService;

    @MockitoBean
    private IdentityAuditClient identityAuditClient;

    @MockitoBean
    private IngestionStatsQuery ingestionStatsQuery;

    @MockitoBean
    private IngestedEventQuery ingestedEventQuery;

    private MockMvc mockMvc;

    @BeforeEach
    void setUpMockMvc() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(this.webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    static Stream<Arguments> matrix() {
        return Arrays.stream(Endpoint.values())
                .flatMap(endpoint -> Arrays.stream(Principal.values())
                        .map(principal -> Arguments.of(endpoint, principal, endpoint.expectedFor(principal))));
    }

    /** Resolves the base path from the controller mapping, so it follows app.api.* moves. */
    private String pathOf(Endpoint endpoint) {
        if (endpoint.controller == null) {
            return endpoint.suffix;
        }
        RequestMapping mapping = endpoint.controller.getAnnotation(RequestMapping.class);
        return environment.resolveRequiredPlaceholders(mapping.value()[0]) + endpoint.suffix;
    }

    private MockHttpServletRequestBuilder requestFor(Endpoint endpoint) {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.request(endpoint.method, pathOf(endpoint));
        if (endpoint.method == HttpMethod.PUT) {
            request.header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(UPDATE_BODY);
        }
        return request;
    }

    @ParameterizedTest(name = "{0} as {1} -> {2}")
    @MethodSource("matrix")
    @DisplayName("Every endpoint answers each Gateway principal with the agreed status")
    void endpoint_asPrincipal_returnsExpectedStatus(Endpoint endpoint, Principal principal, int expected)
            throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder request = principal.apply(requestFor(endpoint));

        // WHEN
        ResultActions result = mockMvc.perform(request);

        // THEN
        result.andExpect(status().is(expected));
        if (expected >= 400) {
            result.andExpect(jsonPath("$.status").value(expected));
            verifyNoInteractions(parameterService, identityAuditClient, ingestionStatsQuery, ingestedEventQuery);
        }
    }
}
