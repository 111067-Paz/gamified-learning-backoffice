package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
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

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
        for (int index = 0; index < 13; index++) {
            final UUID threshold = UUID.randomUUID();
            jdbc.update("INSERT INTO reporting.alert_threshold (id, indicator, course_id, enabled, max_value, created_at) "
                    + "VALUES (?, 'FAILURE_RATE', ?, true, 30, now())", threshold, "threshold-course-" + index);
            jdbc.update("INSERT INTO reporting.alert "
                    + "(id, threshold_id, indicator, course_id, current_value, status, triggered_at, details) "
                    + "VALUES (?, ?, 'FAILURE_RATE', ?, 45, ?, now() - (? * interval '1 minute'), ?)",
                    UUID.randomUUID(), threshold, index == 0 ? null : "course-1",
                    index < 8 ? "ACTIVE" : "RESOLVED", index, "Measured 45 percent");
            jdbc.update("INSERT INTO reporting.manual_alert "
                    + "(id, idempotency_key, course_id, title, message, recipients, notices_count, "
                    + "created_by, created_at, request_hash) "
                    + "VALUES (?, ?, 'course-1', 'Reminder', 'Exam tomorrow', 'ALL_COURSE', 2, "
                    + "'admin', now() - (? * interval '1 minute'), ?)",
                    UUID.randomUUID(), "history-" + index, index, "a".repeat(64));
        }
    }

    @Test
    void alerts_secondPage_returnsOnlyWindowAndTotal() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/history/page?page=1&size=6"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(6)))
                .andExpect(jsonPath("$.total_elements").value(13))
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.size").value(6))
                .andExpect(jsonPath("$.content[0].current_value").value(45))
                .andExpect(jsonPath("$.content[0].threshold_id").isNotEmpty());
    }

    @Test
    void alerts_combinedFiltersAndTranslatedSearch_countsAllMatches() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("/history/page?size=2&status=ACTIVE&courseId=course-1&q=reprobacion&indicators=FAILURE_RATE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.total_elements").value(7));
        mvc.perform(admin("/history/page?platform=true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(1));
        mvc.perform(admin("/history/page?q=missing"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(0));
        mvc.perform(admin("/history/page?q=%25"))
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
        mvc.perform(admin("/history/page?" + query)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/history/page", "/manual/page", "/summary"})
    void history_nonAdmin_returnsForbidden(final String path) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(URL + path).header("X-User-Id", "professor")
                .header("X-User-Roles", "PROFESSOR").header("X-Principal-Type", "user"))
                .andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void historyPage_bothPrefixes_appliesHistoryFilters(final String prefix) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(prefix + "/page?platform=true").header("X-User-Id", "admin")
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total_elements").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void scopedPage_bothPrefixes_returnsMatchingCourse(final String prefix) throws Exception {
        // GIVEN
        final UUID threshold = UUID.randomUUID();
        jdbc.update("INSERT INTO reporting.alert_threshold "
                + "(id, indicator, course_id, enabled, max_value, created_at) "
                + "VALUES (?, 'FAILURE_RATE', 'scoped-course', true, 30, now())", threshold);
        jdbc.update("INSERT INTO reporting.alert "
                + "(id, threshold_id, indicator, course_id, current_value, status, triggered_at) "
                + "VALUES (?, ?, 'FAILURE_RATE', 'scoped-course', 45, 'ACTIVE', now())",
                UUID.randomUUID(), threshold);

        // WHEN / THEN
        mvc.perform(get(prefix + "/paged?courseId=scoped-course&size=6").header("X-User-Id", "admin")
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.total_elements").value(1))
                .andExpect(jsonPath("$.content[0].course_id").value("scoped-course"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/backoffice/reports/alerts", "/api/reports/alerts"})
    void scopedPage_professorWithoutCourse_cannotReadPlatform(final String prefix) throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(get(prefix + "/paged").header("X-User-Id", "professor")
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
        return get(URL + path).header("X-User-Id", "admin")
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user");
    }
}
