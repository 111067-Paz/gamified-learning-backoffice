package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;

import java.time.ZoneId;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@Tag("unit")
class ReportEnginePropertiesTest {

    private static final String PREFIX = "reporting.dynamic.";

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Config.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ReportEngineProperties.class)
    static class Config {
    }

    /** Turns "a=1; b=2" into the prefixed property pairs of the engine. */
    private static String[] pairs(String properties) {
        return Arrays.stream(properties.split("; ")).map(PREFIX::concat).toArray(String[]::new);
    }

    @Test
    @DisplayName("bind - without properties every value takes its default")
    void bind_noProperties_usesDefaults() {
        // GIVEN / WHEN
        runner.run(context -> {
            ReportEngineProperties properties = context.getBean(ReportEngineProperties.class);

            // THEN
            assertEquals(180, properties.getMaxPeriodDays());
            assertEquals(30, properties.getDefaultPeriodDays());
            assertEquals(ZoneId.of("America/Argentina/Cordoba"), properties.getZoneId());
            assertEquals(20_000, properties.getMaxFacts());
        });
    }

    @Test
    @DisplayName("bind - configured values replace the defaults, the zone included")
    void bind_customProperties_overridesDefaults() {
        // GIVEN
        String[] custom = pairs("max-period-days=90; default-period-days=90; zone-id=UTC; max-facts=1");

        // WHEN
        runner.withPropertyValues(custom).run(context -> {
            ReportEngineProperties properties = context.getBean(ReportEngineProperties.class);

            // THEN
            assertNull(context.getStartupFailure());
            assertEquals(90, properties.getMaxPeriodDays());
            assertEquals(90, properties.getDefaultPeriodDays());
            assertEquals(ZoneId.of("UTC"), properties.getZoneId());
            assertEquals(1, properties.getMaxFacts());
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "max-period-days=0",
        "default-period-days=0",
        "default-period-days=-5",
        "default-period-days=181",
        "max-period-days=29",
        "max-period-days=7; default-period-days=8",
        "max-facts=0"
    })
    @DisplayName("bind - a configuration that could never serve a report stops the startup")
    void bind_invalidConfiguration_failsAtStartup(String properties) {
        // GIVEN
        String[] invalid = pairs(properties);

        // WHEN / THEN
        runner.withPropertyValues(invalid).run(context -> {
            Throwable failure = context.getStartupFailure();
            assertNotNull(failure);
            assertInstanceOf(BindValidationException.class, NestedExceptionUtils.getMostSpecificCause(failure));
        });
    }
}
