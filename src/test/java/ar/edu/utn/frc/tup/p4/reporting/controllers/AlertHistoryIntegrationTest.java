package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.Alert;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.AlertEvaluationEngine;
import jakarta.persistence.EntityManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;
import java.math.BigDecimal;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** SQL windows, wire names, validation and ADMIN authorization on real PostgreSQL. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
class AlertHistoryIntegrationTest {
    private static final String URL = "/api/backoffice/reports/alerts";
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));
    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AlertRepository alertRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private AlertEvaluationEngine alertEvaluationEngine;
    private MockMvc mvc;

    @DynamicPropertySource
    static void properties(final DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
        registry.add("reporting.projection.enabled", () -> "false");
    }

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.update("DELETE FROM reporting.alert");
        jdbc.update("DELETE FROM reporting.manual_alert");
        jdbc.update("DELETE FROM reporting.alert_threshold");
        jdbc.update("INSERT INTO reporting.course_organization (course_id, organization_id) "
                + "VALUES ('scoped-course', ?) ON CONFLICT (course_id) DO NOTHING",
                TestOrganizations.ORGANIZATION_ID);
        for (int index = 0; index < 13; index++) {
            final UUID threshold = UUID.randomUUID();
            jdbc.update("INSERT INTO reporting.alert_threshold (organization_id, id, indicator, course_id, enabled, max_value, created_at) "
                    + "VALUES ('11111111-1111-4111-8111-111111111111', ?, 'FAILURE_RATE', ?, true, 30, now())", threshold,
                    index == 0 ? null : "threshold-course-" + index);
            jdbc.update("INSERT INTO reporting.alert "
                    + "(organization_id, id, threshold_id, indicator, course_id, current_value, status, triggered_at, details) "
                    + "VALUES ('11111111-1111-4111-8111-111111111111', ?, ?, 'FAILURE_RATE', ?, 45, ?, now() - (? * interval '1 minute'), ?)",
                    UUID.randomUUID(), threshold, index == 0 ? null : "course-1",
                    index < 8 ? "ACTIVE" : "RESOLVED", index, "Measured 45 percent");
            jdbc.update("INSERT INTO reporting.manual_alert "
                    + "(id, idempotency_key, organization_id, course_id, title, message, recipients, "
                    + "notices_count, created_by, created_at, request_hash) "
                    + "VALUES (?, ?, ?, 'course-1', 'Reminder', 'Exam tomorrow', 'ALL_COURSE', 2, "
                    + "'admin', now() - (? * interval '1 minute'), ?)",
                    UUID.randomUUID(), "history-" + index, TestOrganizations.ORGANIZATION_ID, index,
                    "a".repeat(64));
        }
    }

    @Test
    void alerts_secondPage_returnsOnlyWindowAndTotal() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/page?page=1&size=6"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(6)))
                .andExpect(jsonPath("$.total_elements").value(13))
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.size").value(6))
                .andExpect(jsonPath("$.content[0].current_value").value(45))
                .andExpect(jsonPath("$.content[0].threshold_id").isNotEmpty());
    }

    @Test
    void alerts_combinedFiltersAndTranslatedSearch_countsAllMatches() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/page?size=2&status=ACTIVE&courseId=course-1&q=reprobacion&indicators=FAILURE_RATE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.total_elements").value(7));
        mvc.perform(admin("/page?platform=true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(1));
        mvc.perform(admin("/page?q=missing"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(0));
        mvc.perform(admin("/page?q=%25"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(0));
    }

    @Test
    void alerts_translatedCandidates_preserveExactCourseRestriction() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/page?q=missing&courses=course-1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(12));
        mvc.perform(admin("/page?q=missing&globalMatch=true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(1));
        mvc.perform(admin("/page?q=missing&globalMatch=true&courseId=course-1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(0));
    }

    @Test
    void manual_secondPageAndOutOfRange_returnsBoundedHistory() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/manual/page?page=1&size=10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.total_elements").value(13))
                .andExpect(jsonPath("$.content[0].notices_count").value(2))
                .andExpect(jsonPath("$.content[0].replayed").value(false));
        mvc.perform(admin("/manual/page?page=99&size=10"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.total_elements").value(13));
    }

    @Test
    void summary_historyPresent_returnsCountsWithoutRows() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/summary")).andExpect(status().isOk())
                .andExpect(jsonPath("$.active_alerts").value(8))
                .andExpect(jsonPath("$.manual_alerts").value(13));
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "status=INVALID"})
    void alerts_invalidWindow_returnsBadRequest(final String query) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/page?" + query)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/page", "/manual/page", "/summary"})
    void history_nonAdmin_returnsForbidden(final String path) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(URL + path).header("X-User-Id", "bf71fb39-c884-5276-ae96-b04038e2c1e4")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "PROFESSOR").header("X-Principal-Type", "user"))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void historyPage_bothPrefixes_appliesHistoryFilters(final String prefix) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(prefix + "/page?platform=true").header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void scopedPage_bothPrefixes_returnsMatchingCourse(final String prefix) throws Exception {
        // GIVEN
        final UUID threshold = UUID.randomUUID();
        jdbc.update("INSERT INTO reporting.alert_threshold "
                + "(organization_id, id, indicator, course_id, enabled, max_value, created_at) "
                + "VALUES ('11111111-1111-4111-8111-111111111111', ?, 'FAILURE_RATE', 'scoped-course', true, 30, now())", threshold);
        jdbc.update("INSERT INTO reporting.alert "
                + "(organization_id, id, threshold_id, indicator, course_id, current_value, status, triggered_at) "
                + "VALUES ('11111111-1111-4111-8111-111111111111', ?, ?, 'FAILURE_RATE', 'scoped-course', 45, 'ACTIVE', now())",
                UUID.randomUUID(), threshold);

        // WHEN / THEN
        mvc.perform(get(prefix + "/paged?courseId=scoped-course&size=6").header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.total_elements").value(1))
                .andExpect(jsonPath("$.content[0].course_id").value("scoped-course"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void scopedPage_professorWithoutCourse_cannotReadPlatform(final String prefix) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(prefix + "/paged").header("X-User-Id", "bf71fb39-c884-5276-ae96-b04038e2c1e4")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "PROFESSOR").header("X-Principal-Type", "user"))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts/page", "/api/reports/alerts/page",
            "/api/backoffice/reports/alerts/paged", "/api/reports/alerts/paged"})
    void pages_anonymous_returnsUnauthorized(final String path) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    private MockHttpServletRequestBuilder admin(final String path) {
        return get(URL + path).header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void deleteAlert_existing_preservesRecordAndExcludesAllQueries(final String prefix) throws Exception {
        // GIVEN
        final UUID id = jdbc.queryForObject("SELECT id FROM reporting.alert WHERE course_id IS NULL", UUID.class);
        final UUID threshold = jdbc.queryForObject("SELECT threshold_id FROM reporting.alert WHERE id = ?", UUID.class, id);
        // WHEN
        mvc.perform(delete(prefix + "/" + id).header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isNoContent());
        // THEN
        assertNotNull(jdbc.queryForObject("SELECT deleted_at FROM reporting.alert WHERE id = ?", Object.class, id));
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM reporting.alert WHERE id = ?", String.class, id));
        assertTrue(alertRepository.findById(id).isEmpty());
        assertTrue(alertRepository.findByThresholdIdAndCourseIdAndStatus(threshold, null, AlertStatus.ACTIVE).isEmpty());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM reporting.alert_threshold WHERE id = ?", Integer.class, threshold));
        mvc.perform(admin("/page?platform=true")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(0));
        mvc.perform(admin("/summary")).andExpect(status().isOk())
                .andExpect(jsonPath("$.active_alerts").value(7));
        mvc.perform(admin("?status=ACTIVE")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(7)));
        mvc.perform(admin("/paged?status=ACTIVE")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(7));
        mvc.perform(post(URL + "/" + id + "/resolve").header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isNotFound());
        mvc.perform(post(URL + "/" + id + "/notify").header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isNotFound());
        mvc.perform(delete(URL + "/" + id).header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isNotFound());
        // Removed active rows no longer occupy the unique slot, including global alerts.
        final UUID replacement = new TransactionTemplate(transactionManager).execute(transaction -> {
            final AlertThreshold definition = entityManager.find(AlertThreshold.class, threshold);
            final Alert regenerated = alertEvaluationEngine.evaluate(definition, null, new BigDecimal("46"))
                    .orElseThrow();
            entityManager.flush();
            return regenerated.getId();
        });
        assertNotNull(replacement);
        assertNotEquals(id, replacement);
        assertNotNull(jdbc.queryForObject("SELECT deleted_at FROM reporting.alert WHERE id = ?", Object.class, id));
        mvc.perform(admin("/page?platform=true")).andExpect(status().isOk())
                .andExpect(jsonPath("$.total_elements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(replacement.toString()))
                .andExpect(jsonPath("$.content[0].current_value").value(46));
    }

    @Test
    void deleteAlert_missing_returnsNotFound() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(delete(URL + "/" + UUID.randomUUID()).header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BACKOFFICE_ALERT_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void deleteAlert_invalidUuid_returnsBadRequest(final String prefix) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(delete(prefix + "/not-a-uuid").header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROFESSOR", "STUDENT", "GESTOR"})
    void deleteAlert_nonAdmin_returnsForbidden(final String role) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(delete(URL + "/" + UUID.randomUUID()).header("X-User-Id", "other")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", role).header("X-Principal-Type", "user"))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteAlert_anonymous_returnsUnauthorized() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(delete(URL + "/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
    }

    @Test
    void metricUpdate_loadedBeforeDeletion_doesNotRestoreRemovedAlert() {
        // GIVEN
        final UUID id = jdbc.queryForObject("SELECT id FROM reporting.alert WHERE course_id IS NULL", UUID.class);
        final TransactionTemplate evaluation = new TransactionTemplate(transactionManager);
        final TransactionTemplate removal = new TransactionTemplate(transactionManager);
        removal.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // WHEN: a metric writer retains an entity loaded before a separate committed deletion.
        evaluation.executeWithoutResult(transaction -> {
            final Alert alert = alertRepository.findById(id).orElseThrow();
            removal.executeWithoutResult(other -> jdbc.update(
                    "UPDATE reporting.alert SET deleted_at = now() WHERE id = ?", id));
            alert.setCurrentValue(new BigDecimal("99.00"));
            entityManager.flush();
        });
        // THEN: the stale metric write cannot replace deleted_at with its old null value.
        assertNotNull(jdbc.queryForObject("SELECT deleted_at FROM reporting.alert WHERE id = ?", Object.class, id));
        assertTrue(alertRepository.findById(id).isEmpty());
    }
}
