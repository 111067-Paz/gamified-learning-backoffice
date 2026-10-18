package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.settings.SystemSettingResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.SystemSetting;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.SystemSettingRepository;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessConflictException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Integration tests of the system settings (HU19, S3-10) against a real PostgreSQL
 * (Testcontainers). Flyway runs the real migrations, so the V36 seed, the {@code @Version}
 * column and the transactional outbox are exercised as they run in production. Only
 * PostgreSQL is required: the audit event goes through the outbox, not straight to Kafka.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.flyway.enabled=true",
        "spring.flyway.schemas=administration,reporting",
        "spring.flyway.default-schema=administration"
})
class SystemSettingServiceIntegrationTest {

    /**
     * PostgreSQL container shared by all the tests of this class.
     */
    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("backoffice_db")
            .withUsername("backoffice")
            .withPassword("backoffice");

    /** Acting admin of the changes. */
    private static final String ADMIN_ID = "admin-it";

    /** Use case port under test. */
    private final SystemSettingService systemSettingService;

    /** Repository used to read and to write a stale copy of a setting. */
    private final SystemSettingRepository systemSettingRepository;

    /** Outbox where the audit event must land in the same transaction. */
    private final OutboxMessageRepository outboxMessageRepository;

    /** Opens the transactions that reproduce two admins saving at once. */
    private final PlatformTransactionManager transactionManager;

    /** Reads back the envelope stored in the outbox. */
    private final ObjectMapper objectMapper;

    /**
     * Constructor injection follows the strict injection standard of the
     * project; JUnit needs the {@code @Autowired} for the SpringExtension.
     *
     * @param systemSettingService    use case port under test
     * @param systemSettingRepository repository of the settings
     * @param outboxMessageRepository repository of the transactional outbox
     * @param transactionManager      transaction manager of the application
     * @param objectMapper            JSON mapper of the application
     */
    @Autowired
    SystemSettingServiceIntegrationTest(SystemSettingService systemSettingService,
                                        SystemSettingRepository systemSettingRepository,
                                        OutboxMessageRepository outboxMessageRepository,
                                        PlatformTransactionManager transactionManager,
                                        ObjectMapper objectMapper) {
        this.systemSettingService = systemSettingService;
        this.systemSettingRepository = systemSettingRepository;
        this.outboxMessageRepository = outboxMessageRepository;
        this.transactionManager = transactionManager;
        this.objectMapper = objectMapper;
    }

    @Test
    @DisplayName("update bumps the @Version and writes its audit event to the outbox in the same commit")
    void update_newValue_bumpsVersionAndWritesOutbox() {
        // GIVEN
        int versionBefore = systemSettingRepository.findById("SYS-01").orElseThrow().getVersion();
        long outboxBefore = outboxMessageRepository.count();

        // WHEN
        SystemSettingResponseDto result = systemSettingService.update("SYS-01", "en", ADMIN_ID);

        // THEN
        SystemSetting stored = systemSettingRepository.findById("SYS-01").orElseThrow();
        assertThat(result.getVersion()).isEqualTo(versionBefore + 1);
        assertThat(stored.getVersion()).isEqualTo(versionBefore + 1);
        assertThat(stored.getValue()).isEqualTo("en");
        assertThat(stored.getUpdatedBy()).isEqualTo(ADMIN_ID);
        assertThat(outboxMessageRepository.count()).isEqualTo(outboxBefore + 1);
    }

    @Test
    @DisplayName("a copy read before another admin's save fails the @Version check instead of overwriting it")
    void saveAndFlush_staleCopy_throwsOptimisticLockAndKeepsNewerValue() {
        // GIVEN a copy read before another admin saves SYS-02
        SystemSetting stale = systemSettingRepository.findById("SYS-02").orElseThrow();
        systemSettingService.update("SYS-02", "America/Argentina/Buenos_Aires", ADMIN_ID);
        stale.setValue("UTC");

        // WHEN
        Throwable thrown = catchThrowable(() -> systemSettingRepository.saveAndFlush(stale));

        // THEN
        assertThat(thrown).isInstanceOf(ObjectOptimisticLockingFailureException.class);
        assertThat(systemSettingRepository.findById("SYS-02").orElseThrow().getValue())
                .isEqualTo("America/Argentina/Buenos_Aires");
    }

    @Test
    @DisplayName("update answers conflict when another admin saved first, and the rollback leaves no audit event of its own")
    void update_concurrentSave_throwsConflictAndRollsBackItsAuditEvent() {
        // GIVEN this transaction reads SYS-03 before another admin saves it in its own transaction
        TransactionTemplate firstAdmin = new TransactionTemplate(transactionManager);
        TransactionTemplate secondAdmin = new TransactionTemplate(transactionManager);
        secondAdmin.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        long outboxBefore = outboxMessageRepository.count();

        // WHEN
        Throwable thrown = firstAdmin.execute(status -> {
            systemSettingRepository.findById("SYS-03").orElseThrow();
            secondAdmin.executeWithoutResult(
                    inner -> systemSettingService.update("SYS-03", "yyyy-MM-dd HH:mm", ADMIN_ID));
            Throwable conflict = catchThrowable(
                    () -> systemSettingService.update("SYS-03", "dd-MM-yyyy HH:mm", ADMIN_ID));
            status.setRollbackOnly();
            return conflict;
        });

        // THEN only the save that won is stored and audited
        assertThat(thrown)
                .isInstanceOf(BusinessConflictException.class)
                .hasCauseInstanceOf(ObjectOptimisticLockingFailureException.class);
        BusinessConflictException conflict = (BusinessConflictException) thrown;
        assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflict.getReason())
                .isEqualTo("System setting SYS-03 was modified by another user; reload and try again");
        assertThat(systemSettingRepository.findById("SYS-03").orElseThrow().getValue())
                .isEqualTo("yyyy-MM-dd HH:mm");
        assertThat(outboxMessageRepository.count()).isEqualTo(outboxBefore + 1);
        assertThat(outboxRowsOf("SYS-03")).hasSize(1);
    }

    @Test
    @DisplayName("update writes an audit event with the action, the key, both snapshots and the actor")
    void update_newValue_writesAuditPayload() throws JsonProcessingException {
        // WHEN
        systemSettingService.update("SYS-04", "en-US", ADMIN_ID);

        // THEN
        List<OutboxMessage> rows = outboxRowsOf("SYS-04");
        assertThat(rows).hasSize(1);
        OutboxMessage row = rows.get(0);
        assertThat(row.getEventType()).isEqualTo("SYSTEM_SETTING_CHANGED");
        assertThat(row.getParamKey()).isEqualTo(ADMIN_ID);
        JsonNode payload = objectMapper.readTree(row.getPayload()).get("payload");
        assertThat(payload.get("action").asText()).isEqualTo("SYSTEM_SETTING_CHANGED");
        assertThat(payload.get("target").asText()).isEqualTo("SystemSetting");
        assertThat(payload.get("target_key").asText()).isEqualTo("SYS-04");
        assertThat(payload.get("old_value").get("value").asText()).isEqualTo("es-AR");
        assertThat(payload.get("new_value").get("value").asText()).isEqualTo("en-US");
        assertThat(payload.get("actor_id").asText()).isEqualTo(ADMIN_ID);
        assertThat(payload.get("actor_role").asText()).isEqualTo("ADMIN");
    }

    /**
     * Outbox rows of one setting; each test changes a different key, so they do not mix.
     *
     * @param key setting key
     * @return the rows whose aggregate is that setting
     */
    private List<OutboxMessage> outboxRowsOf(String key) {
        return outboxMessageRepository.findAll().stream()
                .filter(row -> key.equals(row.getAggregateId()))
                .toList();
    }
}
