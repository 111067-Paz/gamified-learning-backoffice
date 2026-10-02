package ar.edu.utn.frc.tup.p4.administration.configs.audit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests of the typed audit settings (06B-T4): binding of app.audit.topic and its fallback.
 */
@Tag("unit")
class AuditPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(EnableAuditProperties.class);

    @Test
    @DisplayName("Without app.audit.topic the topic ratified with T01 is used")
    void bind_topicMissing_usesDefaultTopic() {
        // GIVEN / WHEN
        runner.run(context -> {
            // THEN
            assertThat(context.getBean(AuditProperties.class).resolvedTopic())
                    .isEqualTo(AuditProperties.DEFAULT_TOPIC);
        });
    }

    @Test
    @DisplayName("app.audit.topic is bound from the configuration")
    void bind_topicConfigured_usesIt() {
        // GIVEN
        ApplicationContextRunner configured = runner.withPropertyValues("app.audit.topic=identity.audit.events.v2");

        // WHEN
        configured.run(context -> {
            // THEN
            assertThat(context.getBean(AuditProperties.class).resolvedTopic())
                    .isEqualTo("identity.audit.events.v2");
        });
    }

    @ParameterizedTest(name = "topic \"{0}\" falls back to the default")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("A blank topic never reaches the outbox, which would send it to administration.events")
    void resolvedTopic_blank_returnsDefault(String topic) {
        // GIVEN
        AuditProperties properties = new AuditProperties();
        properties.setTopic(topic);

        // WHEN
        String resolved = properties.resolvedTopic();

        // THEN
        assertEquals(AuditProperties.DEFAULT_TOPIC, resolved);
    }

    @Test
    @DisplayName("A configured topic is trimmed")
    void resolvedTopic_withSpaces_isTrimmed() {
        // GIVEN
        AuditProperties properties = new AuditProperties();
        properties.setTopic("  identity.audit.events  ");

        // WHEN / THEN
        assertEquals("identity.audit.events", properties.resolvedTopic());
    }

    /** Registers only the audit settings in the test context. */
    @EnableConfigurationProperties(AuditProperties.class)
    static class EnableAuditProperties {
    }
}
