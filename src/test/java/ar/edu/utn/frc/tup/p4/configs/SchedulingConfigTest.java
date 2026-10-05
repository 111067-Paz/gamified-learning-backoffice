package ar.edu.utn.frc.tup.p4.configs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Thread pool shared by the scheduled tasks (#6515) and the connection pool
 * they draw from. The test resources replace the production
 * application.properties on the classpath, so the production values are
 * read from their source files.
 */
@Tag("unit")
class SchedulingConfigTest {

    private static final Path BASE_PROPERTIES = Path.of("src", "main", "resources", "application.properties");
    private static final Path PROD_PROPERTIES = Path.of("src", "main", "resources", "application-prod.properties");
    private static final String POOL_SIZE = "spring.task.scheduling.pool.size";
    private static final String AWAIT_TERMINATION = "spring.task.scheduling.shutdown.await-termination";
    private static final String AWAIT_PERIOD = "spring.task.scheduling.shutdown.await-termination-period";
    private static final String CONNECTION_POOL_SIZE = "spring.datasource.hikari.maximum-pool-size";

    // Without the OS environment: a SCHEDULING_POOL_SIZE exported on the
    // machine or in CI must not change what these tests read.
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> context.getEnvironment().getPropertySources()
                    .remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME))
            .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
            .withUserConfiguration(SchedulingConfig.class);

    @Test
    @DisplayName("Without SCHEDULING_POOL_SIZE the scheduled tasks share five threads, one per task")
    void taskScheduler_variableMissing_runsFiveThreads() throws IOException {
        // GIVEN
        ApplicationContextRunner production = runner.withPropertyValues(schedulingProperties());

        // WHEN
        production.run(context -> {
            // THEN
            assertThat(context).hasNotFailed();
            ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);
            assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(5);
        });
    }

    @Test
    @DisplayName("SCHEDULING_POOL_SIZE sets the number of scheduler threads")
    void taskScheduler_variableSet_usesItsValue() throws IOException {
        // GIVEN
        ApplicationContextRunner configured = runner.withPropertyValues(schedulingProperties())
                .withPropertyValues("SCHEDULING_POOL_SIZE=2");

        // WHEN
        configured.run(context -> {
            // THEN
            assertThat(context).hasNotFailed();
            ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);
            assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(2);
        });
    }

    @Test
    @DisplayName("On shutdown the scheduler waits up to 30 seconds for a running task to end")
    void taskScheduler_shutdown_waitsForRunningTasks() throws IOException {
        // GIVEN
        ApplicationContextRunner production = runner.withPropertyValues(schedulingProperties());

        // WHEN
        production.run(context -> {
            // THEN
            assertThat(context).hasNotFailed();
            ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);
            assertThat(ReflectionTestUtils.getField(scheduler, "waitForTasksToCompleteOnShutdown")).isEqualTo(true);
            assertThat(ReflectionTestUtils.getField(scheduler, "awaitTerminationMillis")).isEqualTo(30_000L);
        });
    }

    @Test
    @DisplayName("The connection pool is the same in every profile and leaves most connections to requests")
    void connectionPool_productionDefaults_exceedsTheBackgroundThreads() throws IOException {
        // GIVEN
        String basePool = property(BASE_PROPERTIES, CONNECTION_POOL_SIZE);
        String prodPool = property(PROD_PROPERTIES, CONNECTION_POOL_SIZE);
        MockEnvironment withoutVariables = new MockEnvironment();

        // WHEN
        int connections = Integer.parseInt(withoutVariables.resolvePlaceholders(basePool));
        int schedulerThreads = Integer.parseInt(
                withoutVariables.resolvePlaceholders(property(BASE_PROPERTIES, POOL_SIZE)));

        // THEN
        assertThat(prodPool).isEqualTo(basePool);
        assertThat(connections).isEqualTo(20);
        assertThat(connections).isGreaterThan(2 * schedulerThreads);
    }

    private static String[] schedulingProperties() throws IOException {
        return new String[] {
            POOL_SIZE + "=" + property(BASE_PROPERTIES, POOL_SIZE),
            AWAIT_TERMINATION + "=" + property(BASE_PROPERTIES, AWAIT_TERMINATION),
            AWAIT_PERIOD + "=" + property(BASE_PROPERTIES, AWAIT_PERIOD)
        };
    }

    private static String property(Path file, String key) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        String value = properties.getProperty(key);
        assertThat(value).as("%s in %s", key, file).isNotNull();
        return value;
    }
}
