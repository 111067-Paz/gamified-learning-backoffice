package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.AlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.services.AlertEvaluatorService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testing cruzado de las tareas de Team Member 06 (S3-27, S3-28) para HU23.
 * Runs the alert notification flow end to end on PostgreSQL with the real Flyway schema:
 * V37 duration and notification columns, POST /reports/alerts/{id}/notify against the real
 * ManualNoticeService (notice_dispatch rows and outbox events), the cohort roster check,
 * the teacher scope and the rollback of notified_at when the dispatch fails.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Tag("integration")
@DisplayName("HU23 alert duration and notify endpoint on PostgreSQL (testing cruzado teammate S3-27, S3-28)")
class AlertNotifyEndpointsIntegrationTest {

    private static final String COURSE = "CURS-NOTIFY-1";
    private static final String OTHER_COURSE = "CURS-NOTIFY-2";
    private static final String ADMIN_ID = "usr-admin-notify";
    private static final String PROFESSOR_ID = "usr-prof-notify";
    private static final String NOTIFY_URL = "/api/backoffice/reports/alerts/{id}/notify";
    private static final String THRESHOLDS_URL = "/api/backoffice/reports/alert-thresholds";
    private static final String NOTICE_EVENT = "MANUAL_STUDENT_NOTICE_REQUESTED";
    private static final String APP_ROLE = "alert_notify_app_it";

    private static final UUID STUDENT_FAILED = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID STUDENT_PASSING = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID STUDENT_OUTSIDE = UUID.fromString("33333333-3333-4333-8333-333333333333");

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @MockitoBean
    private TeacherMembershipPort teacherMembershipPort;

    private final WebApplicationContext webApplicationContext;
    private final JdbcTemplate jdbcTemplate;
    private final AlertEvaluatorService alertEvaluatorService;
    private final TransactionTemplate writeTransaction;

    private MockMvc mockMvc;

    AlertNotifyEndpointsIntegrationTest(final WebApplicationContext webApplicationContext,
                                        final JdbcTemplate jdbcTemplate,
                                        final AlertEvaluatorService alertEvaluatorService,
                                        final PlatformTransactionManager transactionManager) {
        this.webApplicationContext = webApplicationContext;
        this.jdbcTemplate = jdbcTemplate;
        this.alertEvaluatorService = alertEvaluatorService;
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    @DynamicPropertySource
    static void registerPostgres(final DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
        registry.add("reporting.projection.enabled", () -> "false");
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();

        jdbcTemplate.update("DELETE FROM administration.outbox_message WHERE event_type = ?", NOTICE_EVENT);
        jdbcTemplate.update("DELETE FROM reporting.notice_dispatch");
        jdbcTemplate.update("DELETE FROM reporting.alert");
        jdbcTemplate.update("DELETE FROM reporting.alert_threshold");
        jdbcTemplate.update("DELETE FROM reporting.student_activity_summary");
        jdbcTemplate.update("DELETE FROM reporting.cohort_roster");

        enroll(COURSE, STUDENT_FAILED, 3);
        enroll(COURSE, STUDENT_PASSING, 0);
        enroll(OTHER_COURSE, STUDENT_OUTSIDE, 2);

        when(teacherMembershipPort.isMember(anyString(), anyString())).thenReturn(false);
        when(teacherMembershipPort.isMember(eq(COURSE), eq(PROFESSOR_ID))).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ---------------------------------------------------------------- S3-27

    @Test
    @DisplayName("S3-27: threshold duration travels HTTP -> DB -> evaluated alert -> GET alerts")
    void duration_createdThroughHttp_isPersistedAndInheritedByTheAlert() throws Exception {
        // GIVEN a course whose failure rate is 50% (1 of 2 settled challenges per student on average)
        final String body = """
                {
                    "indicator": "FAILURE_RATE",
                    "course_id": "CURS-NOTIFY-1",
                    "min_value": 0.00,
                    "max_value": 10.00,
                    "enabled": true,
                    "duration_minutes": 45
                }
                """;

        // WHEN the threshold is created and evaluated over HTTP
        final MvcResult created = mockMvc.perform(asUser(post(THRESHOLDS_URL), "ADMIN", ADMIN_ID).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.duration_minutes").value(45))
                .andReturn();
        final String thresholdId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        mockMvc.perform(asUser(post("/api/backoffice/reports/alerts/evaluate"), "ADMIN", ADMIN_ID))
                .andExpect(status().isOk());

        // THEN the column holds the value and the triggered alert carries it on the wire
        assertEquals(45, jdbcTemplate.queryForObject(
                "SELECT duration_minutes FROM reporting.alert_threshold WHERE id = ?::uuid",
                Integer.class, thresholdId));
        mockMvc.perform(asUser(get("/api/backoffice/reports/alerts"), "ADMIN", ADMIN_ID)
                        .param("courseId", COURSE)
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].threshold_id").value(thresholdId))
                .andExpect(jsonPath("$[0].duration_minutes").value(45))
                .andExpect(jsonPath("$[0].notified_at").doesNotExist());
    }

    @ParameterizedTest(name = "duration_minutes = {0} is rejected with 400")
    @ValueSource(ints = {0, 10, 20, 50})
    @DisplayName("S3-27: the API rejects a duration under 15 or off the 15-minute step and writes nothing")
    void duration_offTheFifteenMinuteStep_returns400(final int minutes) throws Exception {
        // GIVEN
        final String body = "{\"indicator\": \"FAILURE_RATE\", \"course_id\": \"" + COURSE + "\", "
                + "\"min_value\": 0, \"max_value\": 10, \"duration_minutes\": " + minutes + "}";

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(THRESHOLDS_URL), "ADMIN", ADMIN_ID).content(body));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.alert_threshold", Integer.class));
    }

    @Test
    @DisplayName("S3-27: the V37 CHECK constraints reject an invalid duration written around the API")
    void duration_writtenDirectlyToTheTables_isRejectedByTheCheckConstraints() {
        // GIVEN a valid threshold to hang the alert from
        final UUID thresholdId = insertThreshold(COURSE, "FAILURE_RATE");

        // WHEN / THEN both tables refuse a value that is not a multiple of 15
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "UPDATE reporting.alert_threshold SET duration_minutes = 20 WHERE id = ?", thresholdId));
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO reporting.alert (id, threshold_id, indicator, course_id, current_value, duration_minutes) "
                        + "VALUES (?, ?, 'FAILURE_RATE', ?, 50, 14)",
                UUID.randomUUID(), thresholdId, COURSE));
    }

    // ---------------------------------------------------------------- S3-28

    @Test
    @DisplayName("S3-28: ADMIN with explicit student_ids writes notified_at/by, notice rows and outbox events")
    void notify_adminWithExplicitStudents_persistsNoticesAndOutbox() throws Exception {
        // GIVEN an active alert of the course
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");
        final String body = "{\"student_ids\": [\"" + STUDENT_FAILED + "\", \"" + STUDENT_PASSING + "\"], "
                + "\"reason\": \"  Please review the last two challenges  \"}";

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID).content(body));

        // THEN the response reports the dispatch
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(alertId.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.notified_by").value(ADMIN_ID))
                .andExpect(jsonPath("$.notified_at").isNotEmpty())
                .andExpect(jsonPath("$.dispatched_notices_count").value(2));

        // AND the alert row is marked
        final Map<String, Object> alertRow = jdbcTemplate.queryForMap(
                "SELECT notified_at, notified_by FROM reporting.alert WHERE id = ?", alertId);
        assertNotNull(alertRow.get("notified_at"));
        assertEquals(ADMIN_ID, alertRow.get("notified_by"));

        // AND one notice per student was stored with the deterministic idempotency key and trimmed reason
        final List<Map<String, Object>> notices = jdbcTemplate.queryForList(
                "SELECT idempotency_key, course_id, reason, requested_by FROM reporting.notice_dispatch "
                        + "ORDER BY idempotency_key");
        assertThat(notices).extracting(row -> row.get("idempotency_key")).containsExactly(
                "alert-" + alertId + "-student-" + STUDENT_FAILED,
                "alert-" + alertId + "-student-" + STUDENT_PASSING);
        assertThat(notices).allSatisfy(row -> {
            assertEquals(COURSE, row.get("course_id"));
            assertEquals("Please review the last two challenges", row.get("reason"));
            assertEquals(ADMIN_ID, row.get("requested_by"));
        });

        // AND the same transaction appended one outbox event per notice
        assertEquals(2, countNoticeEvents());
    }

    @Test
    @DisplayName("S3-28: without student_ids a FAILURE_RATE alert notifies only students with failed challenges")
    void notify_withoutBody_resolvesFailedStudentsFromTheCohort() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID));

        // THEN only the student with challenges_failed > 0 is notified, with the alert details as reason
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.dispatched_notices_count").value(1));
        assertEquals(List.of(STUDENT_FAILED), jdbcTemplate.queryForList(
                "SELECT student_id FROM reporting.notice_dispatch", UUID.class));
        assertEquals("Failure rate above the threshold", jdbcTemplate.queryForObject(
                "SELECT reason FROM reporting.notice_dispatch", String.class));
    }

    @Test
    @DisplayName("S3-28: a second notify returns 409 and dispatches nothing new (persistent lock)")
    void notify_twice_secondCallReturns409WithoutNewNotices() throws Exception {
        // GIVEN an alert already notified once
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");
        mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID)).andExpect(status().isOk());
        final OffsetDateTime firstNotifiedAt = notifiedAt(alertId);

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", "usr-admin-other"));

        // THEN
        result.andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
        assertEquals(firstNotifiedAt, notifiedAt(alertId));
        assertEquals(ADMIN_ID, jdbcTemplate.queryForObject(
                "SELECT notified_by FROM reporting.alert WHERE id = ?", String.class, alertId));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.notice_dispatch", Integer.class));
        assertEquals(1, countNoticeEvents());
    }

    @Test
    @DisplayName("S3-28: a student outside the cohort returns 400 and rolls back notified_at")
    void notify_studentNotEnrolled_returns400AndRollsBackTheLock() throws Exception {
        // GIVEN a student enrolled in another course
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");
        final String body = "{\"student_ids\": [\"" + STUDENT_FAILED + "\", \"" + STUDENT_OUTSIDE + "\"]}";

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID).content(body));

        // THEN nothing survives: the alert can still be notified later
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        assertNull(notifiedAt(alertId));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.notice_dispatch", Integer.class));
        assertEquals(0, countNoticeEvents());
    }

    @Test
    @DisplayName("S3-28: a CSAT alert without student_ids returns 400 and leaves the alert notifiable")
    void notify_csatAlertWithoutStudents_returns400AndKeepsTheAlertOpen() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "CSAT_SATISFACTION");

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID));

        // THEN
        result.andExpect(status().isBadRequest());
        assertNull(notifiedAt(alertId));
    }

    @Test
    @DisplayName("S3-28: a resolved alert returns 400 and a missing one returns 404")
    void notify_resolvedOrMissingAlert_isRejected() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");
        jdbcTemplate.update("UPDATE reporting.alert SET status = 'RESOLVED', resolved_at = now() WHERE id = ?", alertId);

        // WHEN / THEN
        mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID))
                .andExpect(status().isBadRequest());
        mockMvc.perform(asUser(post(NOTIFY_URL, UUID.randomUUID()), "ADMIN", ADMIN_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
        assertNull(notifiedAt(alertId));
    }

    @Test
    @DisplayName("S3-28: a reason over 450 characters returns 400 before touching the alert")
    void notify_reasonTooLong_returns400() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");
        final String body = "{\"reason\": \"" + "x".repeat(451) + "\"}";

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "ADMIN", ADMIN_ID).content(body));

        // THEN
        result.andExpect(status().isBadRequest());
        assertNull(notifiedAt(alertId));
    }

    @Test
    @DisplayName("S3-28: a PROFESSOR teaching the course can notify; the actor is the professor")
    void notify_professorOfTheCourse_returns200() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "PROFESSOR", PROFESSOR_ID));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.notified_by").value(PROFESSOR_ID));
        assertEquals(PROFESSOR_ID, jdbcTemplate.queryForObject(
                "SELECT requested_by FROM reporting.notice_dispatch", String.class));
    }

    @Test
    @DisplayName("S3-28: a PROFESSOR of another course gets 403 and the alert is untouched")
    void notify_professorOfAnotherCourse_returns403() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(OTHER_COURSE, "FAILURE_RATE");

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), "PROFESSOR", PROFESSOR_ID));

        // THEN
        result.andExpect(status().isForbidden());
        assertNull(notifiedAt(alertId));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.notice_dispatch", Integer.class));
    }

    @ParameterizedTest(name = "{0} gets 403")
    @ValueSource(strings = {"STUDENT", "GESTOR"})
    @DisplayName("S3-28: roles other than ADMIN and PROFESSOR cannot notify")
    void notify_otherRoles_returns403(final String role) throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(NOTIFY_URL, alertId), role, "usr-" + role));

        // THEN
        result.andExpect(status().isForbidden());
        assertNull(notifiedAt(alertId));
    }

    @Test
    @DisplayName("S3-28: without Gateway identity headers notify returns 401")
    void notify_withoutIdentity_returns401() throws Exception {
        // GIVEN
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");

        // WHEN
        final ResultActions result = mockMvc.perform(post(NOTIFY_URL, alertId).contentType(MediaType.APPLICATION_JSON));

        // THEN
        result.andExpect(status().isUnauthorized());
        assertNull(notifiedAt(alertId));
    }

    @Test
    @Disabled("Bug found in cross testing: notifyAlert reads the alert before applying the RLS scope, "
            + "so it returns 404 under a non-superuser role (issue #211)")
    @DisplayName("S3-28 under RLS: notify works when the transaction runs as a non-superuser role")
    void notify_underRowLevelSecurityAsApplicationRole_marksTheAlert() {
        // GIVEN an unprivileged role, so FORCE ROW LEVEL SECURITY applies as in a non-superuser deployment
        createApplicationRole();
        final UUID alertId = insertActiveAlert(COURSE, "FAILURE_RATE");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                ADMIN_ID, null, List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        // WHEN
        final AlertResponseDto response = writeTransaction.execute(status -> {
            jdbcTemplate.execute("SET LOCAL ROLE " + APP_ROLE);
            return alertEvaluatorService.notifyAlert(alertId, null);
        });

        // THEN
        assertNotNull(response);
        assertEquals(1, response.getDispatchedNoticesCount());
        assertNotNull(notifiedAt(alertId));
    }

    private static MockHttpServletRequestBuilder asUser(final MockHttpServletRequestBuilder builder,
                                                        final String role,
                                                        final String userId) {
        return builder
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Principal-Type", "user")
                .header("X-User-Id", userId)
                .header("X-User-Roles", role);
    }

    private void enroll(final String courseId, final UUID studentId, final int challengesFailed) {
        jdbcTemplate.update("INSERT INTO reporting.cohort_roster (course_id, student_id, enrolled_at) VALUES (?, ?, now())",
                courseId, studentId.toString());
        jdbcTemplate.update(
                "INSERT INTO reporting.student_activity_summary (course_id, student_id, attempts, failed, "
                        + "challenges_passed, challenges_failed, risk_level) VALUES (?, ?, 4, ?, 1, ?, 'YELLOW')",
                courseId, studentId.toString(), challengesFailed, challengesFailed);
    }

    private UUID insertThreshold(final String courseId, final String indicator) {
        final UUID id = UUID.randomUUID();
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reporting.alert_threshold (id, indicator, course_id, min_value, max_value, enabled, "
                        + "created_at, updated_at, duration_minutes) VALUES (?, ?, ?, ?, ?, true, ?, ?, 30)",
                id, indicator, courseId, BigDecimal.ZERO, BigDecimal.TEN, now, now);
        return id;
    }

    private UUID insertActiveAlert(final String courseId, final String indicator) {
        final UUID thresholdId = insertThreshold(courseId, indicator);
        final UUID id = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO reporting.alert (id, threshold_id, indicator, course_id, current_value, status, "
                        + "details, duration_minutes) VALUES (?, ?, ?, ?, 50, 'ACTIVE', "
                        + "'Failure rate above the threshold', 30)",
                id, thresholdId, indicator, courseId);
        return id;
    }

    private OffsetDateTime notifiedAt(final UUID alertId) {
        return jdbcTemplate.queryForObject(
                "SELECT notified_at FROM reporting.alert WHERE id = ?", OffsetDateTime.class, alertId);
    }

    private int countNoticeEvents() {
        final Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM administration.outbox_message WHERE event_type = ?", Integer.class, NOTICE_EVENT);
        return count == null ? 0 : count;
    }

    private void createApplicationRole() {
        jdbcTemplate.execute("DO $$ BEGIN "
                + "IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '" + APP_ROLE + "') THEN "
                + "CREATE ROLE " + APP_ROLE + " NOLOGIN NOSUPERUSER NOBYPASSRLS; "
                + "END IF; END $$");
        jdbcTemplate.execute("GRANT USAGE ON SCHEMA reporting, administration TO " + APP_ROLE);
        jdbcTemplate.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES "
                + "IN SCHEMA reporting, administration TO " + APP_ROLE);
    }
}
