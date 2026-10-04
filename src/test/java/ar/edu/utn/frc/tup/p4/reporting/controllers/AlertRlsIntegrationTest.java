package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.entities.AlertIndicator;
import ar.edu.utn.frc.tup.p4.reporting.entities.AlertThreshold;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertThresholdRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScope;
import ar.edu.utn.frc.tup.p4.reporting.services.access.TenantContext;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests on PostgreSQL verifying Row Level Security (RLS) policies
 * on alert_threshold and alert tables (HU14, V23).
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Tag("integration")
@DisplayName("Alerts and Thresholds Row Level Security on PostgreSQL (HU14)")
class AlertRlsIntegrationTest {

    private static final String COURSE_A = "CURS-RLS-A";
    private static final String COURSE_B = "CURS-RLS-B";

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    private final JdbcTemplate jdbcTemplate;
    private final TenantContext tenantContext;
    private final AlertThresholdRepository alertThresholdRepository;
    private final TransactionTemplate readOnlyTransaction;

    AlertRlsIntegrationTest(final JdbcTemplate jdbcTemplate,
                            final TenantContext tenantContext,
                            final AlertThresholdRepository alertThresholdRepository,
                            final PlatformTransactionManager transactionManager) {
        this.jdbcTemplate = jdbcTemplate;
        this.tenantContext = tenantContext;
        this.alertThresholdRepository = alertThresholdRepository;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    @DynamicPropertySource
    static void registerPostgres(final DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM reporting.alert");
        jdbcTemplate.update("DELETE FROM reporting.alert_threshold");

        insertThreshold(null, AlertIndicator.FAILURE_RATE, BigDecimal.valueOf(30));
        insertThreshold(COURSE_A, AlertIndicator.FAILURE_RATE, BigDecimal.valueOf(25));
        insertThreshold(COURSE_B, AlertIndicator.HIGH_RISK_STUDENTS_RATE, BigDecimal.valueOf(20));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Scope ALL: sees global thresholds and all course thresholds")
    void findAll_scopeAll_seesGlobalAndAllCourses() {
        readOnlyTransaction.executeWithoutResult(status -> {
            // GIVEN
            tenantContext.apply(ReportScope.all());

            // WHEN
            final List<AlertThreshold> results = alertThresholdRepository.findAll();

            // THEN
            assertEquals(3, results.size());
        });
    }

    @Test
    @DisplayName("Scope Course A: sees only Course A thresholds and hides global and Course B")
    void findAll_scopeCourseA_seesOnlyCourseA() {
        readOnlyTransaction.executeWithoutResult(status -> {
            // GIVEN
            tenantContext.apply(ReportScope.ofCourse(COURSE_A));

            // WHEN
            final List<AlertThreshold> results = alertThresholdRepository.findAll();

            // THEN
            assertEquals(1, results.size());
            assertEquals(COURSE_A, results.get(0).getCourseId());
        });
    }

    @Test
    @DisplayName("Unset scope: fail-closed hides all rows")
    void findAll_unsetScope_failClosedHidesAll() {
        readOnlyTransaction.executeWithoutResult(status -> {
            // GIVEN
            // No tenantContext.apply is executed

            // WHEN
            final List<AlertThreshold> results = alertThresholdRepository.findAll();

            // THEN
            assertTrue(results.isEmpty());
        });
    }

    private void insertThreshold(final String courseId, final AlertIndicator indicator, final BigDecimal maxValue) {
        final OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        jdbcTemplate.update(
                "INSERT INTO reporting.alert_threshold (id, indicator, course_id, min_value, max_value, enabled, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, true, ?, ?)",
                UUID.randomUUID(), indicator.name(), courseId, BigDecimal.ZERO, maxValue, now, now);
    }
}
