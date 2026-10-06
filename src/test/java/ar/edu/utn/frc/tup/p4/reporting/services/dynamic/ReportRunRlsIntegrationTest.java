package ar.edu.utn.frc.tup.p4.reporting.services.dynamic;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportConfigDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportDimension;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportMetric;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRowDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRunRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportRunResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportTemplateDto;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportTemplateService;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TeacherMembershipPort;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ActivityQueryStrategy;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportPeriodResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportPlan;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Dynamic report engine (US-15) on a real PostgreSQL with the row level
 * security of V20: the real chain ReportRunService, ScopedReportRunner,
 * ReportScopeResolver, TenantContext and repositories, with the catalog and
 * the saved templates (V21) behind their adapters. Only the T02 membership
 * is a mock. The explicit course filter of the engine would pass most cases
 * without RLS; the policies themselves are proven by the two tests that ask
 * the strategy for more than the scope applied to the transaction.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Tag("integration")
@DisplayName("Dynamic report run on PostgreSQL with row level security (US-15)")
class ReportRunRlsIntegrationTest {

    private static final String RUN_PATH = "/api/backoffice/reports/run";
    private static final String COURSE_A = "CURS-A";
    private static final String COURSE_B = "CURS-B";
    private static final String PROFESSOR = "usr-professor-a";
    private static final String ADMIN = "usr-admin-1";
    private static final LocalDate FROM = LocalDate.of(2026, 9, 1);
    private static final LocalDate TO = LocalDate.of(2026, 9, 30);
    private static final String INSIDE_PERIOD = "2026-09-10T15:00:00Z";

    /** Real PostgreSQL instance, same image as the project compose. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    /** Courses service membership: false (fail-closed) unless a test says otherwise. */
    @MockitoBean
    private TeacherMembershipPort teacherMembershipPort;

    /** The real tenant context, watched to count how often a run applies its scope. */
    @MockitoSpyBean
    private TenantContext tenantContext;

    private final WebApplicationContext webApplicationContext;
    private final JdbcTemplate jdbcTemplate;
    private final ReportRunService reportRunService;
    private final ReportTemplateService reportTemplateService;
    private final ReportScopeResolver reportScopeResolver;
    private final ActivityQueryStrategy activityQueryStrategy;
    private final ReportPeriodResolver reportPeriodResolver;
    private final TransactionTemplate readOnlyTransaction;

    private MockMvc mockMvc;

    ReportRunRlsIntegrationTest(WebApplicationContext webApplicationContext, JdbcTemplate jdbcTemplate,
                                ReportRunService reportRunService, ReportTemplateService reportTemplateService,
                                ReportScopeResolver reportScopeResolver,
                                ActivityQueryStrategy activityQueryStrategy,
                                ReportPeriodResolver reportPeriodResolver,
                                PlatformTransactionManager transactionManager) {
        this.webApplicationContext = webApplicationContext;
        this.jdbcTemplate = jdbcTemplate;
        this.reportRunService = reportRunService;
        this.reportTemplateService = reportTemplateService;
        this.reportScopeResolver = reportScopeResolver;
        this.activityQueryStrategy = activityQueryStrategy;
        this.reportPeriodResolver = reportPeriodResolver;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
    }

    /**
     * Loads two courses through the container superuser, which bypasses RLS:
     * course A has 3 attempts of its two students, course B has 2 of its one.
     * The attempt of a student outside the read model must never be counted.
     */
    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).apply(springSecurity()).build();
        jdbcTemplate.update("DELETE FROM reporting.report_template");
        jdbcTemplate.update("DELETE FROM reporting.student_activity_summary");
        insertStudent(COURSE_A, "a-1", "GREEN");
        insertStudent(COURSE_A, "a-2", "RED");
        insertStudent(COURSE_B, "b-1", "GREEN");
        insertAttempt("evt-a-1", COURSE_A, "a-1");
        insertAttempt("evt-a-2", COURSE_A, "a-1");
        insertAttempt("evt-a-3", COURSE_A, "a-2");
        insertAttempt("evt-a-ghost", COURSE_A, "not-in-the-read-model");
        insertAttempt("evt-b-1", COURSE_B, "b-1");
        insertAttempt("evt-b-2", COURSE_B, "b-1");
        when(teacherMembershipPort.isMember(COURSE_A, PROFESSOR)).thenReturn(true);
        clearInvocations(tenantContext);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("A professor of course A gets only the row of A, with its own attempts (A to A)")
    void run_professorOfTheCourse_returnsOnlyItsCourseRow() {
        // GIVEN
        authenticateAs(PROFESSOR, "PROFESSOR");

        // WHEN
        ReportRunResponseDto response = reportRunService.run(inline(weeklyActivityByCourse(COURSE_A)));

        // THEN
        assertEquals(List.of(ReportMetric.WEEKLY_ACTIVITY), response.getMetrics());
        assertEquals(List.of(), response.getUnavailableMetrics());
        assertEquals(1, response.getTotalElements());
        assertEquals(List.of(COURSE_A), coursesOf(response));
        assertActivity(3, response.getRows().get(0));
    }

    @Test
    @DisplayName("One run applies its scope to the transaction exactly once")
    void run_professorOfTheCourse_appliesTheScopeOnce() {
        // GIVEN
        authenticateAs(PROFESSOR, "PROFESSOR");

        // WHEN
        reportRunService.run(inline(weeklyActivityByCourse(COURSE_A)));

        // THEN
        verify(tenantContext, times(1)).apply(any());
        verify(tenantContext).apply(ReportScope.ofCourse(COURSE_A));
    }

    @Test
    @DisplayName("A professor of course A asking for course B is denied and nothing is applied (A to B)")
    void run_professorOfAnotherCourse_isDenied() {
        // GIVEN: member of A only; the mock answers false for B
        authenticateAs(PROFESSOR, "PROFESSOR");
        ReportRunRequestDto request = inline(weeklyActivityByCourse(COURSE_B));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> reportRunService.run(request));
        verify(tenantContext, never()).apply(any());
    }

    @Test
    @DisplayName("A professor never runs the platform report, even being a member of a course")
    void run_professorWithoutCourse_isDenied() {
        // GIVEN
        authenticateAs(PROFESSOR, "PROFESSOR");
        ReportRunRequestDto request = inline(weeklyActivityByCourse(null));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> reportRunService.run(request));
    }

    @Test
    @DisplayName("ADMIN without course reads the platform: the rows of A and of B, ordered by course")
    void run_adminWithoutCourse_returnsEveryCourse() {
        // GIVEN
        authenticateAs(ADMIN, "ADMIN");

        // WHEN
        ReportRunResponseDto response = reportRunService.run(inline(weeklyActivityByCourse(null)));

        // THEN
        assertEquals(List.of(COURSE_A, COURSE_B), coursesOf(response));
        assertActivity(3, response.getRows().get(0));
        assertActivity(2, response.getRows().get(1));
        verify(tenantContext, times(1)).apply(ReportScope.all());
    }

    @Test
    @DisplayName("The risk distribution is read from the read model under the scope of the course")
    void run_riskDistributionOfTheCourse_countsOnlyItsStudents() {
        // GIVEN
        authenticateAs(PROFESSOR, "PROFESSOR");
        ReportConfigDto config = ReportConfigDto.builder().courseId(COURSE_A)
                .metrics(List.of(ReportMetric.RISK_DISTRIBUTION))
                .groupBy(List.of(ReportDimension.RISK_LEVEL)).build();

        // WHEN
        ReportRunResponseDto response = reportRunService.run(inline(config));

        // THEN: one GREEN and one RED in A; the GREEN student of B is not counted
        long students = response.getRows().stream()
                .map(row -> row.getValues().get(ReportMetric.RISK_DISTRIBUTION))
                .filter(value -> value != null)
                .mapToLong(BigDecimal::longValueExact).sum();
        assertEquals(2, students);
    }

    @Test
    @DisplayName("Inside a course A scope the database hides course B even if the strategy is asked for it")
    void execute_scopeOfAnotherCourseThanTheApplied_databaseHidesItsRows() {
        // GIVEN: the transaction is scoped to A, but the strategy is asked for B and for the platform
        authenticateAs(PROFESSOR, "PROFESSOR");
        ReportPlan plan = planByCourse();

        // WHEN
        List<List<ReportRowDto>> rows = readOnlyTransaction.execute(status -> {
            reportScopeResolver.resolve(COURSE_A);
            return List.of(
                    activityQueryStrategy.execute(plan, ReportScope.ofCourse(COURSE_B)),
                    activityQueryStrategy.execute(plan, ReportScope.all()));
        });

        // THEN: nothing of B, and the platform read shrinks to A
        assertEquals(List.of(), rows.get(0));
        assertEquals(1, rows.get(1).size());
        assertEquals(COURSE_A, rows.get(1).get(0).getDimensions().get(ReportDimension.COURSE));
        assertActivity(3, rows.get(1).get(0));
    }

    @Test
    @DisplayName("The strategy called without the transaction of a resolved scope is rejected")
    void execute_withoutTransaction_isRejected() {
        // GIVEN
        ReportPlan plan = planByCourse();
        ReportScope scope = ReportScope.ofCourse(COURSE_A);

        // WHEN / THEN
        assertThrows(IllegalTransactionStateException.class, () -> activityQueryStrategy.execute(plan, scope));
    }

    @Test
    @DisplayName("A saved template runs by id, end to end over the table of V21")
    void run_ownTemplate_runsItsSavedDefinition() {
        // GIVEN
        authenticateAs(PROFESSOR, "PROFESSOR");
        long templateId = saveTemplate(PROFESSOR, COURSE_A);
        clearInvocations(tenantContext);

        // WHEN
        ReportRunResponseDto response = reportRunService.run(ReportRunRequestDto.builder()
                .templateId(templateId).build());

        // THEN
        assertEquals(List.of(COURSE_A), coursesOf(response));
        assertActivity(3, response.getRows().get(0));
        verify(tenantContext, times(1)).apply(ReportScope.ofCourse(COURSE_A));
    }

    @Test
    @DisplayName("The template of someone else answers 404 like a missing one, even to an ADMIN")
    void run_templateOfAnotherOwner_isNotFoundLikeAMissingOne() {
        // GIVEN
        authenticateAs(PROFESSOR, "PROFESSOR");
        long foreignId = saveTemplate(PROFESSOR, COURSE_A);
        long missingId = foreignId + 1_000;
        clearInvocations(tenantContext);
        authenticateAs(ADMIN, "ADMIN");

        // WHEN
        ResourceNotFoundException foreign = assertThrows(ResourceNotFoundException.class,
                () -> reportRunService.run(ReportRunRequestDto.builder().templateId(foreignId).build()));
        ResourceNotFoundException missing = assertThrows(ResourceNotFoundException.class,
                () -> reportRunService.run(ReportRunRequestDto.builder().templateId(missingId).build()));

        // THEN
        assertEquals(HttpStatus.NOT_FOUND, foreign.getStatusCode());
        assertEquals(missing.getStatusCode(), foreign.getStatusCode());
        assertEquals("Report template %d was not found".formatted(foreignId), foreign.getReason());
        assertEquals("Report template %d was not found".formatted(missingId), missing.getReason());
        verify(tenantContext, never()).apply(any());
    }

    @Test
    @DisplayName("The course of a template is authorized again when it runs: a lost membership is 403")
    void run_ownTemplateAfterLosingTheCourse_isDenied() {
        // GIVEN: saved while teaching A; then T02 stops confirming the membership
        authenticateAs(PROFESSOR, "PROFESSOR");
        long templateId = saveTemplate(PROFESSOR, COURSE_A);
        when(teacherMembershipPort.isMember(COURSE_A, PROFESSOR)).thenReturn(false);
        ReportRunRequestDto request = ReportRunRequestDto.builder().templateId(templateId).build();

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> reportRunService.run(request));
    }

    @Test
    @DisplayName("Over HTTP: the member gets 200 with only its course, the foreign course gets 403 in ErrorApi")
    void postRun_professor_returnsItsCourseAndIsDeniedTheOther() throws Exception {
        // GIVEN: member of A only

        // WHEN
        ResultActions own = mockMvc.perform(runAs(PROFESSOR, "PROFESSOR", COURSE_A));
        ResultActions foreign = mockMvc.perform(runAs(PROFESSOR, "PROFESSOR", COURSE_B));

        // THEN
        own.andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1))
                .andExpect(jsonPath("$.rows[0].dimensions.COURSE").value(COURSE_A))
                .andExpect(jsonPath("$.rows[0].values.WEEKLY_ACTIVITY").value(3))
                .andExpect(jsonPath("$.unavailable_metrics.length()").value(0))
                .andExpect(jsonPath("$.freshness.sources[0].source_team").value("T03"))
                .andExpect(content().string(not(containsString(COURSE_B))));
        foreign.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    private static ReportConfigDto weeklyActivityByCourse(String courseId) {
        return ReportConfigDto.builder().courseId(courseId)
                .metrics(List.of(ReportMetric.WEEKLY_ACTIVITY))
                .groupBy(List.of(ReportDimension.COURSE))
                .from(FROM).to(TO).build();
    }

    private static ReportRunRequestDto inline(ReportConfigDto config) {
        return ReportRunRequestDto.builder().config(config).build();
    }

    private ReportPlan planByCourse() {
        return new ReportPlan(List.of(ReportMetric.WEEKLY_ACTIVITY), List.of(ReportDimension.COURSE), List.of(),
                reportPeriodResolver.resolve(FROM, TO));
    }

    private long saveTemplate(String ownerId, String courseId) {
        ReportTemplateDto saved = reportTemplateService.create(ownerId, ReportTemplateDto.builder()
                .name("Weekly activity").courseId(courseId).config(weeklyActivityByCourse(courseId)).build());
        return saved.getId();
    }

    private static List<String> coursesOf(ReportRunResponseDto response) {
        return response.getRows().stream().map(row -> row.getDimensions().get(ReportDimension.COURSE)).toList();
    }

    private static void assertActivity(int expected, ReportRowDto row) {
        BigDecimal value = row.getValues().get(ReportMetric.WEEKLY_ACTIVITY);
        assertTrue(value != null && BigDecimal.valueOf(expected).compareTo(value) == 0,
                () -> "Expected " + expected + " attempts but was " + value);
    }

    private static MockHttpServletRequestBuilder runAs(String userId, String roles, String courseId) {
        String body = "{\"config\": {\"course_id\": \"" + courseId + "\", \"metrics\": [\"WEEKLY_ACTIVITY\"], "
                + "\"group_by\": [\"COURSE\"], \"from\": \"" + FROM + "\", \"to\": \"" + TO + "\"}, "
                + "\"page\": 0, \"size\": 50}";
        return post(RUN_PATH).contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Principal-Type", "user")
                .header("X-User-Id", userId)
                .header("X-User-Roles", roles);
    }

    private static void authenticateAs(String userId, String role) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private void insertStudent(String courseId, String studentId, String riskLevel) {
        jdbcTemplate.update("INSERT INTO reporting.student_activity_summary "
                        + "(course_id, student_id, attempts, passed, failed, risk_level) VALUES (?, ?, 0, 0, 0, ?)",
                courseId, studentId, riskLevel);
    }

    // ingested_event is append-only (a trigger rejects DELETE), so the events
    // are loaded once and every later attempt to load them again is a no-op.
    private void insertAttempt(String eventId, String courseId, String studentId) {
        String payload = "{\"id_course\": \"%s\", \"id_user\": \"%s\", \"result\": {\"status\": \"APPROVED\"}}"
                .formatted(courseId, studentId);
        jdbcTemplate.update("INSERT INTO reporting.ingested_event "
                        + "(event_id, source_team, topic, event_type, producer, occurred_at, payload) "
                        + "VALUES (?, 'T03', 'challenges.events', 'CHALLENGE_COMPLETED', 'challenges-service', "
                        + "?::timestamptz, ?::jsonb) ON CONFLICT (topic, event_id) DO NOTHING",
                eventId, INSIDE_PERIOD, payload);
    }
}
