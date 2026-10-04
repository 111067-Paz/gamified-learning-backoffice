package ar.edu.utn.frc.tup.p4.configs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Size of the thread pool shared by the scheduled tasks (#6515). The test
 * resources replace the production application.properties on the classpath,
 * so the production value is read from its source file.
 */
@Tag("unit")
class SchedulingConfigTest {

    private static final Path PRODUCTION_PROPERTIES = Path.of("src", "main", "resources", "application.properties");
    private static final String POOL_SIZE = "spring.task.scheduling.pool.size";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
            .withUserConfiguration(SchedulingConfig.class);

    @Test
    @DisplayName("Without SCHEDULING_POOL_SIZE the scheduled tasks share four threads, not one")
    void taskScheduler_variableMissing_runsFourThreads() throws IOException {
        // GIVEN
        ApplicationContextRunner production = runner.withPropertyValues(POOL_SIZE + "=" + productionPoolSize());

        // WHEN
        production.run(context -> {
            ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);

            // THEN
            assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(4);
        });
    }

    @Test
    @DisplayName("SCHEDULING_POOL_SIZE sets the number of scheduler threads")
    void taskScheduler_variableSet_usesItsValue() throws IOException {
        // GIVEN
        ApplicationContextRunner configured = runner.withPropertyValues(
                POOL_SIZE + "=" + productionPoolSize(), "SCHEDULING_POOL_SIZE=2");

        // WHEN
        configured.run(context -> {
            ThreadPoolTaskScheduler scheduler = context.getBean(ThreadPoolTaskScheduler.class);

            // THEN
            assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(2);
        });
    }

    private static String productionPoolSize() throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(PRODUCTION_PROPERTIES, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        String value = properties.getProperty(POOL_SIZE);
        assertThat(value).as("%s in %s", POOL_SIZE, PRODUCTION_PROPERTIES).isNotNull();
        return value;
    }
}
