package ar.edu.utn.frc.tup.p4.administration.controllers.llm.calibration;

import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.LocalDateTime;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.ok;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end tests of the calibration status of the active evaluator model
 * (HU07, 07-T4, Taiga #4548): a request with the Gateway headers goes through
 * security, the controller, the service, the real T07 client and the real
 * parameters registry, against the WireMock of
 * {@link T07WireMockIntegrationTestBase}. The T07 bodies follow its code
 * (DeploymentResponse and the Page of CalibrationRunResponse of tpi-llm), and
 * PAR-14 is read from the H2 registry through JsonValueConverter.
 */
class LlmActiveCalibrationWireMockIntegrationTest extends T07WireMockIntegrationTestBase {

    private static final String FACADE_PATH = "/api/backoffice/llm/models/active/calibration";
    private static final String T07_ACTIVE_MODEL_URL = "/api/llm/admin/evaluator-models/active";
    private static final String T07_RUNS_URL = "/api/llm/admin/institutional-calibration/runs";
    private static final String TOLERANCE_KEY = "PAR-14";
    private static final String ACTIVE_DEPLOYMENT = "5f0c2d1e-0000-4000-8000-000000000001";
    private static final String OTHER_DEPLOYMENT = "5f0c2d1e-0000-4000-8000-000000000002";

    /** The active evaluator model as T07 answers it (DeploymentResponse, snake_case). */
    private static final String T07_ACTIVE_MODEL = """
            {"id":"5f0c2d1e-0000-4000-8000-000000000001","credential_id":"c-1","provider_key":"anthropic",
             "credential_name":"main","model_id":"claude-sonnet","state":"ACTIVE",
             "created_at":"2026-10-01T10:00:00Z","candidate_slot":null,"chat_verified_at":null,"capabilities":{}}
            """;

    @Autowired
    private GlobalParameterRepository globalParameterRepository;

    @BeforeEach
    void seedTolerance() {
        saveTolerance(5, 10);
    }

    @AfterEach
    void removeTolerance() {
        globalParameterRepository.findByParamKey(TOLERANCE_KEY).ifPresent(globalParameterRepository::delete);
    }

    /**
     * Stores PAR-14 in the H2 registry (Flyway does not run on H2), updating
     * the row when it is already there.
     *
     * @param average   largest mean error accepted
     * @param dimension largest error accepted for a single case
     */
    private void saveTolerance(int average, int dimension) {
        GlobalParameter tolerance = globalParameterRepository.findByParamKey(TOLERANCE_KEY)
                .orElseGet(() -> GlobalParameter.builder()
                        .paramKey(TOLERANCE_KEY)
                        .name("Tolerancia de calibración")
                        .status("CONFIRMED")
                        .valueType("OBJECT")
                        .updatedBy("it-4548")
                        .build());
        tolerance.setValue(Map.of("average", average, "dimension", dimension));
        tolerance.setUpdatedAt(LocalDateTime.now());
        globalParameterRepository.saveAndFlush(tolerance);
    }

    /**
     * Builds one institutional run as T07 answers it (CalibrationRunResponse).
     *
     * @param id           run id
     * @param deploymentId deployment the run was executed against
     * @param state        state of T07
     * @param measures     the mae_final and max_individual_error fields, or the failure fields
     * @return the run as JSON
     */
    private static String run(String id, String deploymentId, String state, String measures) {
        return "{\"id\":\"" + id + "\",\"course_id\":null,\"stage\":\"PLATFORM\",\"state\":\"" + state + "\","
                + "\"progress\":100,\"model_deployment_id\":\"" + deploymentId + "\"," + measures + ","
                + "\"created_at\":\"2026-10-06T12:00:00Z\",\"finished_at\":\"2026-10-06T12:05:00Z\"}";
    }

    private static String measured(double maeFinal, int maxIndividualError) {
        return "\"mae_final\":" + maeFinal + ",\"max_individual_error\":" + maxIndividualError
                + ",\"failure_code\":null";
    }

    private static void t07Answers(String activeModel, String... runs) {
        GATEWAY.stubFor(get(urlEqualTo(T07_ACTIVE_MODEL_URL)).willReturn(okJson(activeModel)));
        GATEWAY.stubFor(get(urlEqualTo(T07_RUNS_URL))
                .willReturn(okJson("{\"items\":[" + String.join(",", runs) + "]}")));
    }

    private static MockHttpServletRequestBuilder calibrationAsAdmin() {
        return asAdmin(MockMvcRequestBuilders.get(FACADE_PATH));
    }

    @Test
    @DisplayName("The ADMIN gets the active model, its latest run and the PAR-14 of the registry in snake_case")
    void getActiveCalibration_activeModelWithRuns_returnsModelLatestRunAndTolerance() throws Exception {
        // GIVEN T07 lists the newest run first; the second one is older
        t07Answers(T07_ACTIVE_MODEL,
                run("run-new", ACTIVE_DEPLOYMENT, "PASSED", measured(3.25, 8)),
                run("run-old", ACTIVE_DEPLOYMENT, "FAILED", measured(6.5, 12)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model_id").value("claude-sonnet"))
                .andExpect(jsonPath("$.run.run_id").value("run-new"))
                .andExpect(jsonPath("$.run.state").value("PASSED"))
                .andExpect(jsonPath("$.run.mae_final").value(3.25))
                .andExpect(jsonPath("$.run.max_individual_error").value(8))
                .andExpect(jsonPath("$.run.finished_at").value("2026-10-06T12:05:00Z"))
                .andExpect(jsonPath("$.tolerance.average").value(5))
                .andExpect(jsonPath("$.tolerance.dimension").value(10));
    }

    @Test
    @DisplayName("Runs of other models are ignored, even when they are newer")
    void getActiveCalibration_newerRunOfAnotherModel_returnsTheRunOfTheActiveModel() throws Exception {
        // GIVEN the newest run belongs to the calibration target, not to the active model
        t07Answers(T07_ACTIVE_MODEL,
                run("run-candidate", OTHER_DEPLOYMENT, "RUNNING", "\"mae_final\":null"),
                run("run-active", ACTIVE_DEPLOYMENT, "PASSED", measured(2.0, 4)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.run.run_id").value("run-active"))
                .andExpect(jsonPath("$.run.state").value("PASSED"));
    }

    @Test
    @DisplayName("An active model that never ran a calibration has a null run and still the tolerance")
    void getActiveCalibration_activeModelNeverCalibrated_returnsNullRun() throws Exception {
        // GIVEN
        t07Answers(T07_ACTIVE_MODEL, run("run-candidate", OTHER_DEPLOYMENT, "PASSED", measured(1.0, 2)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model_id").value("claude-sonnet"))
                .andExpect(jsonPath("$.run").value(nullValue()))
                .andExpect(jsonPath("$.tolerance.average").value(5));
    }

    @Test
    @DisplayName("Without an active model (200 with an empty body) the answer is 204 and the runs are not read")
    void getActiveCalibration_noActiveModel_returns204WithoutReadingTheRuns() throws Exception {
        // GIVEN T07 answers its orElse(null): 200 without a body
        GATEWAY.stubFor(get(urlEqualTo(T07_ACTIVE_MODEL_URL)).willReturn(ok()));

        // WHEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        // THEN
        GATEWAY.verify(0, getRequestedFor(urlEqualTo(T07_RUNS_URL)));
    }

    @Test
    @DisplayName("EXPIRED and a technical FAILED are relayed as T07 sent them, never recomputed")
    void getActiveCalibration_expiredAndTechnicalFailure_areRelayedUnchanged() throws Exception {
        // GIVEN the latest run failed for a technical reason, without measures
        t07Answers(T07_ACTIVE_MODEL,
                run("run-failed", ACTIVE_DEPLOYMENT, "FAILED",
                        "\"mae_final\":null,\"max_individual_error\":null,\"failure_code\":\"PROVIDER_TIMEOUT\""),
                run("run-expired", ACTIVE_DEPLOYMENT, "EXPIRED", measured(3.0, 7)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.run.run_id").value("run-failed"))
                .andExpect(jsonPath("$.run.state").value("FAILED"))
                .andExpect(jsonPath("$.run.mae_final").value(nullValue()))
                .andExpect(jsonPath("$.run.max_individual_error").value(nullValue()));
    }

    @Test
    @DisplayName("A new PAR-14 shows up at once, and the state of T07 is not recomputed against it")
    void getActiveCalibration_toleranceChanged_returnsTheNewToleranceAndTheSameState() throws Exception {
        // GIVEN a PASSED run with a mean error above the new average
        saveTolerance(2, 6);
        t07Answers(T07_ACTIVE_MODEL, run("run-new", ACTIVE_DEPLOYMENT, "PASSED", measured(3.25, 8)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tolerance.average").value(2))
                .andExpect(jsonPath("$.tolerance.dimension").value(6))
                .andExpect(jsonPath("$.run.state").value("PASSED"));
    }

    @Test
    @DisplayName("Without PAR-14 in the registry the answer is 500 in the ErrorApi shape")
    void getActiveCalibration_toleranceMissing_returns500ErrorApi() throws Exception {
        // GIVEN
        removeTolerance();
        t07Answers(T07_ACTIVE_MODEL, run("run-new", ACTIVE_DEPLOYMENT, "PASSED", measured(3.25, 8)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.BEFORE_METHOD)
    @DisplayName("One request asks T07 with two tokens: golden-set for the model, institutional for the runs")
    void getActiveCalibration_anyCall_usesTheScopeOfEachRouteGroup() throws Exception {
        // GIVEN a fresh context, so both tokens are requested and not read from the cache
        t07Answers(T07_ACTIVE_MODEL, run("run-new", ACTIVE_DEPLOYMENT, "PASSED", measured(3.25, 8)));

        // WHEN
        mockMvc.perform(calibrationAsAdmin()).andExpect(status().isOk());

        // THEN
        GATEWAY.verify(1, postRequestedFor(urlEqualTo(TOKEN_URL))
                .withRequestBody(matchingJsonPath("$.scope", equalTo(GOLDEN_SET_SCOPE))));
        GATEWAY.verify(1, postRequestedFor(urlEqualTo(TOKEN_URL))
                .withRequestBody(matchingJsonPath("$.scope", equalTo(INSTITUTIONAL_SCOPE))));
        GATEWAY.verify(getRequestedFor(urlEqualTo(T07_ACTIVE_MODEL_URL))
                .withHeader("Authorization", equalTo("Bearer " + SERVICE_TOKEN)));
        GATEWAY.verify(getRequestedFor(urlEqualTo(T07_RUNS_URL))
                .withHeader("Authorization", equalTo("Bearer " + SERVICE_TOKEN)));
    }

    @Test
    @DisplayName("An unavailable T07 answers 503 in the ErrorApi shape")
    void getActiveCalibration_t07Unavailable_returns503ErrorApi() throws Exception {
        // GIVEN
        GATEWAY.stubFor(get(urlEqualTo(T07_ACTIVE_MODEL_URL)).willReturn(aResponse().withStatus(503)));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    @Test
    @DisplayName("A 403 of T07 while listing the runs is a Backoffice credential problem: 502 in ErrorApi")
    void getActiveCalibration_t07RefusesTheRuns_returns502ErrorApi() throws Exception {
        // GIVEN the model is read, but the runs route refuses the institutional token
        GATEWAY.stubFor(get(urlEqualTo(T07_ACTIVE_MODEL_URL)).willReturn(okJson(T07_ACTIVE_MODEL)));
        GATEWAY.stubFor(get(urlEqualTo(T07_RUNS_URL)).willReturn(aResponse().withStatus(403)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"type\":\"about:blank\",\"status\":403,\"error\":\"forbidden\"}")));

        // WHEN / THEN
        mockMvc.perform(calibrationAsAdmin())
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value(502));
    }

    @Test
    @DisplayName("A PROFESSOR is rejected with 403 before any call to T07")
    void getActiveCalibration_professor_returns403WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder professor = asProfessor(MockMvcRequestBuilders.get(FACADE_PATH));

        // WHEN
        mockMvc.perform(professor).andExpect(status().isForbidden());

        // THEN
        assertT07NeverCalled();
    }

    @Test
    @DisplayName("A request without Gateway identity is rejected with 401 before any call to T07")
    void getActiveCalibration_withoutIdentity_returns401WithoutCallingT07() throws Exception {
        // GIVEN
        MockHttpServletRequestBuilder anonymous = MockMvcRequestBuilders.get(FACADE_PATH);

        // WHEN
        mockMvc.perform(anonymous).andExpect(status().isUnauthorized());

        // THEN
        assertT07NeverCalled();
    }
}
