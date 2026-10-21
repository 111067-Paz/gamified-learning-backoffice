package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ManualAlertRecipients;
import ar.edu.utn.frc.tup.p4.reporting.services.ManualAlertService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Manual alerts end to end on PostgreSQL with the real Flyway schema (V46): POST and GET
 * /reports/alerts/manual, the notices and outbox events written in the same transaction, the
 * Idempotency-Key replay, the course scope of a professor, the rollback when the outbox fails
 * and the row level security of manual_alert under a non-superuser role.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Tag("integration")
@DisplayName("Manual alerts on PostgreSQL (#11865)")
class ManualAlertIntegrationTest {

    private static final String COURSE = "CURS-MANUAL-1";
    private static final String OTHER_COURSE = "CURS-MANUAL-2";
    private static final String ADMIN_ID = "usr-admin-manual";
    private static final String PROFESSOR_ID = "usr-prof-manual";
    private static final String URL = "/api/backoffice/reports/alerts/manual";
    private static final String NOTICE_EVENT = "MANUAL_STUDENT_NOTICE_REQUESTED";
    private static final String APP_ROLE = "manual_alert_app_it";
    private static final String FORBIDDEN_MESSAGE = "Access denied: insufficient permissions";
    private static final String MESSAGE = "El recuperatorio es el lunes a las 18.";
    private static final String REJECT_CONSTRAINT = "ck_it_reject_second_manual_notice";

    private static final UUID STUDENT_A = UUID.fromString("aaaaaaaa-1111-4111-8111-111111111111");
    private static final UUID STUDENT_B = UUID.fromString("bbbbbbbb-2222-4222-8222-222222222222");
    private static final UUID STUDENT_OUTSIDE = UUID.fromString("cccccccc-3333-4333-8333-333333333333");

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @MockitoBean
    private TeacherMembershipPort teacherMembershipPort;

    private final WebApplicationContext webApplicationContext;
    private final JdbcTemplate jdbcTemplate;
    private final ManualAlertService manualAlertService;
    private final TransactionTemplate writeTransaction;

    private MockMvc mockMvc;

    ManualAlertIntegrationTest(final WebApplicationContext webApplicationContext,
                               final JdbcTemplate jdbcTemplate,
                               final ManualAlertService manualAlertService,
                               final PlatformTransactionManager transactionManager) {
        this.webApplicationContext = webApplicationContext;
        this.jdbcTemplate = jdbcTemplate;
        this.manualAlertService = manualAlertService;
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
        jdbcTemplate.update("DELETE FROM reporting.manual_alert");
        jdbcTemplate.update("DELETE FROM reporting.cohort_roster");

        enroll(COURSE, STUDENT_A);
        enroll(COURSE, STUDENT_B);
        enroll(OTHER_COURSE, STUDENT_OUTSIDE);

        when(teacherMembershipPort.isMember(anyString(), anyString())).thenReturn(false);
        when(teacherMembershipPort.isMember(eq(COURSE), eq(PROFESSOR_ID))).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ADMIN to the whole course: 201, the alert row, one notice and one outbox event per student")
    void createManualAlert_adminWholeCourse_storesTheAlertNoticesAndOutbox() throws Exception {
        // GIVEN
        final String body = body(COURSE, "ALL_COURSE", List.of());

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID)
                .header("Idempotency-Key", "key-all").content(body));

        // THEN the response describes the alert in snake_case
        final MvcResult created = result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.course_id").value(COURSE))
                .andExpect(jsonPath("$.title").value("Recuperatorio"))
                .andExpect(jsonPath("$.message").value(MESSAGE))
                .andExpect(jsonPath("$.recipients").value("ALL_COURSE"))
                .andExpect(jsonPath("$.notices_count").value(2))
                .andExpect(jsonPath("$.created_by").value(ADMIN_ID))
                .andExpect(jsonPath("$.created_at").isNotEmpty())
                .andExpect(jsonPath("$.replayed").value(false))
                .andReturn();
        final String alertId = JsonPath.read(created.getResponse().getContentAsString(), "$.id");

        // AND the alert row is stored once
        final Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT course_id, title, message, recipients, notices_count FROM reporting.manual_alert WHERE id = ?::uuid",
                alertId);
        assertEquals(COURSE, row.get("course_id"));
        assertEquals("ALL_COURSE", row.get("recipients"));
        assertEquals(2, row.get("notices_count"));

        // AND each enrolled student got the message, never the title
        final List<Map<String, Object>> notices = jdbcTemplate.queryForList(
                "SELECT idempotency_key, student_id, reason FROM reporting.notice_dispatch ORDER BY idempotency_key");
        assertThat(notices).extracting(notice -> notice.get("idempotency_key")).containsExactly(
                "manual-alert-" + alertId + "-student-" + STUDENT_A,
                "manual-alert-" + alertId + "-student-" + STUDENT_B);
        assertThat(notices).allSatisfy(notice -> assertEquals(MESSAGE, notice.get("reason")));

        // AND the same transaction queued one event per student, keyed by the student
        assertThat(jdbcTemplate.queryForList(
                "SELECT param_key FROM administration.outbox_message WHERE event_type = ? ORDER BY param_key",
                String.class, NOTICE_EVENT)).containsExactly(STUDENT_A.toString(), STUDENT_B.toString());
    }

    @Test
    @DisplayName("PROFESSOR of the course to chosen students: 201 and one notice per chosen student")
    void createManualAlert_professorSelectedStudents_notifiesOnlyThem() throws Exception {
        // GIVEN
        final String body = body(COURSE, "SELECTED", List.of(STUDENT_B));

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "PROFESSOR", PROFESSOR_ID)
                .header("Idempotency-Key", "key-selected").content(body));

        // THEN
        result.andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipients").value("SELECTED"))
                .andExpect(jsonPath("$.notices_count").value(1))
                .andExpect(jsonPath("$.created_by").value(PROFESSOR_ID));
        assertEquals(List.of(STUDENT_B), jdbcTemplate.queryForList(
                "SELECT student_id FROM reporting.notice_dispatch", UUID.class));
        assertEquals(1, countNoticeEvents());
    }

    @Test
    @DisplayName("The same Idempotency-Key again: 200, replayed, and nothing new is stored or sent")
    void createManualAlert_repeatedKey_replaysWithoutNewNotices() throws Exception {
        // GIVEN
        final String body = body(COURSE, "ALL_COURSE", List.of());
        final MvcResult first = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID)
                        .header("Idempotency-Key", "key-replay").content(body))
                .andExpect(status().isCreated())
                .andReturn();
        final String alertId = JsonPath.read(first.getResponse().getContentAsString(), "$.id");

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID)
                .header("Idempotency-Key", "key-replay").content(body));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(alertId))
                .andExpect(jsonPath("$.replayed").value(true));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.manual_alert", Integer.class));
        assertEquals(2, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.notice_dispatch", Integer.class));
        assertEquals(2, countNoticeEvents());
    }

    @Test
    @DisplayName("A PROFESSOR on a course they do not teach: 403 and nothing stored")
    void createManualAlert_professorForeignCourse_returns403() throws Exception {
        // GIVEN
        final String body = body(OTHER_COURSE, "ALL_COURSE", List.of());

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "PROFESSOR", PROFESSOR_ID)
                .header("Idempotency-Key", "key-foreign").content(body));

        // THEN
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));
        assertNothingStored();
    }

    @Test
    @DisplayName("A chosen student from another course: 400 with ErrorApi and nothing stored")
    void createManualAlert_studentOutsideTheCourse_returns400() throws Exception {
        // GIVEN
        final String body = body(COURSE, "SELECTED", List.of(STUDENT_A, STUDENT_OUTSIDE));

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID)
                .header("Idempotency-Key", "key-outside").content(body));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message")
                        .value("Student " + STUDENT_OUTSIDE + " is not enrolled in course " + COURSE));
        assertNothingStored();
    }

    @Test
    @DisplayName("Without Idempotency-Key: 400 and nothing stored")
    void createManualAlert_withoutIdempotencyKey_returns400() throws Exception {
        // GIVEN
        final String body = body(COURSE, "ALL_COURSE", List.of());

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID).content(body));

        // THEN
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.status").value(400));
        assertNothingStored();
    }

    @Test
    @DisplayName("A message over 450 characters: 400 naming the field as it travels")
    void createManualAlert_messageTooLong_returns400() throws Exception {
        // GIVEN
        final String body = "{\"course_id\": \"" + COURSE + "\", \"title\": \"Aviso\", "
                + "\"message\": \"" + "m".repeat(451) + "\", \"recipients\": \"ALL_COURSE\"}";

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID)
                .header("Idempotency-Key", "key-long").content(body));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("message must contain at most 450 characters")));
        assertNothingStored();
    }

    @Test
    @DisplayName("When the outbox fails on the second notice, the alert and the first notice roll back")
    void createManualAlert_outboxFailsMidway_rollsBackEverything() throws Exception {
        // GIVEN the database accepts the first student's event and rejects the second one
        jdbcTemplate.execute("ALTER TABLE administration.outbox_message ADD CONSTRAINT " + REJECT_CONSTRAINT
                + " CHECK (event_type <> '" + NOTICE_EVENT + "' OR param_key <> '" + STUDENT_B + "')");
        final String body = body(COURSE, "ALL_COURSE", List.of());

        // WHEN
        final ResultActions result;
        try {
            result = mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID)
                    .header("Idempotency-Key", "key-rollback").content(body));
        } finally {
            jdbcTemplate.execute("ALTER TABLE administration.outbox_message DROP CONSTRAINT " + REJECT_CONSTRAINT);
        }

        // THEN nothing survives: no alert, no notice, no event
        result.andExpect(status().is5xxServerError());
        assertNothingStored();
    }

    @Test
    @DisplayName("GET: a PROFESSOR lists their course, and without a course gets 403")
    void getManualAlerts_professor_listsOnlyTheirCourse() throws Exception {
        // GIVEN one alert in each course
        mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID).header("Idempotency-Key", "key-list-1")
                .content(body(COURSE, "ALL_COURSE", List.of()))).andExpect(status().isCreated());
        mockMvc.perform(asUser(post(URL), "ADMIN", ADMIN_ID).header("Idempotency-Key", "key-list-2")
                .content(body(OTHER_COURSE, "ALL_COURSE", List.of()))).andExpect(status().isCreated());

        // WHEN
        final ResultActions ownCourse = mockMvc.perform(asUser(get(URL), "PROFESSOR", PROFESSOR_ID)
                .param("courseId", COURSE));
        final ResultActions noCourse = mockMvc.perform(asUser(get(URL), "PROFESSOR", PROFESSOR_ID));
        final ResultActions platform = mockMvc.perform(asUser(get(URL), "ADMIN", ADMIN_ID));

        // THEN
        ownCourse.andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].course_id").value(COURSE));
        noCourse.andExpect(status().isForbidden());
        platform.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
    }

    @ParameterizedTest(name = "{0} gets 403")
    @ValueSource(strings = {"STUDENT", "GESTOR"})
    @DisplayName("Roles other than ADMIN and PROFESSOR cannot create manual alerts")
    void createManualAlert_otherRoles_returns403(final String role) throws Exception {
        // GIVEN
        final String body = body(COURSE, "ALL_COURSE", List.of());

        // WHEN
        final ResultActions result = mockMvc.perform(asUser(post(URL), role, "usr-" + role)
                .header("Idempotency-Key", "key-" + role).content(body));

        // THEN
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(FORBIDDEN_MESSAGE));
        assertNothingStored();
    }

    @Test
    @DisplayName("Under row level security as a non-superuser role the scope is applied before writing")
    void create_underRowLevelSecurityAsApplicationRole_storesTheAlert() {
        // GIVEN an unprivileged role, so FORCE ROW LEVEL SECURITY applies as in a non-superuser deployment
        createApplicationRole();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                PROFESSOR_ID, null, List.of(new SimpleGrantedAuthority("ROLE_PROFESSOR"))));
        final ManualAlertRequestDto request = ManualAlertRequestDto.builder()
                .courseId(COURSE).title("Recuperatorio").message(MESSAGE)
                .recipients(ManualAlertRecipients.ALL_COURSE).build();

        // WHEN
        final ManualAlertResponseDto response = writeTransaction.execute(status -> {
            jdbcTemplate.execute("SET LOCAL ROLE " + APP_ROLE);
            return manualAlertService.create(request, "key-rls");
        });

        // THEN
        assertNotNull(response);
        assertEquals(2, response.getNoticesCount());
        assertEquals(1, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.manual_alert", Integer.class));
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

    private static String body(final String courseId, final String recipients, final List<UUID> studentIds) {
        final String ids = studentIds.stream().map(id -> "\"" + id + "\"").reduce((a, b) -> a + ", " + b).orElse("");
        return "{\"course_id\": \"" + courseId + "\", \"title\": \"  Recuperatorio  \", "
                + "\"message\": \"  " + MESSAGE + "  \", \"recipients\": \"" + recipients + "\", "
                + "\"student_ids\": [" + ids + "]}";
    }

    private void enroll(final String courseId, final UUID studentId) {
        jdbcTemplate.update("INSERT INTO reporting.cohort_roster (course_id, student_id, enrolled_at) VALUES (?, ?, now())",
                courseId, studentId.toString());
    }

    private int countNoticeEvents() {
        final Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM administration.outbox_message WHERE event_type = ?", Integer.class, NOTICE_EVENT);
        return count == null ? 0 : count;
    }

    private void assertNothingStored() {
        assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.manual_alert", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("SELECT count(*) FROM reporting.notice_dispatch", Integer.class));
        assertEquals(0, countNoticeEvents());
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
