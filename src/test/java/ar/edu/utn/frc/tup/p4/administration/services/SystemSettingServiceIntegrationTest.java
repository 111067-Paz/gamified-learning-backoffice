package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.settings.SystemSettingResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.SystemSetting;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.SystemSettingRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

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

    /**
     * Constructor injection follows the strict injection standard of the
     * project; JUnit needs the {@code @Autowired} for the SpringExtension.
     *
     * @param systemSettingService    use case port under test
     * @param systemSettingRepository repository of the settings
     * @param outboxMessageRepository repository of the transactional outbox
     */
    @Autowired
    SystemSettingServiceIntegrationTest(SystemSettingService systemSettingService,
                                        SystemSettingRepository systemSettingRepository,
                                        OutboxMessageRepository outboxMessageRepository) {
        this.systemSettingService = systemSettingService;
        this.systemSettingRepository = systemSettingRepository;
        this.outboxMessageRepository = outboxMessageRepository;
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
}
