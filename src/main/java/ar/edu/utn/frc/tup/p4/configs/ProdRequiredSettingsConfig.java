package ar.edu.utn.frc.tup.p4.configs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/**
 * Startup guard of the prod profile: the service does not start unless every
 * setting without a safe default is provided. application-prod.properties
 * declares them with no fallback, so a variable that does not exist already
 * fails its placeholder; this guard also stops one that exists but is blank
 * (an unset Compose variable reaches the container as an empty string).
 * The message names the settings and variables, never their values.
 */
@Configuration
@Profile("prod")
public class ProdRequiredSettingsConfig {

    /** Settings that must be non-blank in prod, with the variables behind. */
    static final Map<String, String> REQUIRED_SETTINGS = Map.of(
            "spring.datasource.url", "SPRING_DATASOURCE_URL or DB_URL",
            "spring.datasource.username", "SPRING_DATASOURCE_USERNAME or DB_USER",
            "spring.datasource.password", "SPRING_DATASOURCE_PASSWORD or DB_PASSWORD",
            "spring.kafka.bootstrap-servers", "SPRING_KAFKA_BOOTSTRAP_SERVERS",
            "app.integration.gateway.base-url", "GATEWAY_URL");

    /**
     * Origin check of the Gateway: it must be declared, but empty is valid.
     * T01 confirmed the Gateway sends no shared secret, so trust relies on
     * network isolation and the check stays off; a value turns it on.
     */
    static final String GATEWAY_SHARED_SECRET = "app.security.gateway.shared-secret";

    /** Variable behind {@link #GATEWAY_SHARED_SECRET}, as the message shows it. */
    private static final String SECRET_VARIABLE =
            "GATEWAY_SHARED_SECRET, empty keeps the check off";

    /** Switch of the Eureka client; its URL is required only while it is on. */
    static final String EUREKA_ENABLED = "eureka.client.enabled";

    /** Eureka server URL, required in prod while the Eureka client is on. */
    static final String EUREKA_URL = "eureka.client.service-url.defaultZone";

    /**
     * Registers the check as a BeanFactoryPostProcessor, so it runs before any
     * bean exists: nothing connects to a database or broker without settings.
     * @param environment the application environment
     * @return the post processor that verifies the required settings
     */
    @Bean
    public static BeanFactoryPostProcessor prodRequiredSettingsGuard(Environment environment) {
        return beanFactory -> verify(environment);
    }

    /**
     * Fails with an IllegalStateException when a required setting is missing.
     * @param environment the environment to read the settings from
     */
    static void verify(Environment environment) {
        List<String> missing = new ArrayList<>();
        REQUIRED_SETTINGS.forEach((key, variables) -> {
            if (isMissing(environment, key)) {
                missing.add(key + " (" + variables + ")");
            }
        });
        if (environment.getProperty(EUREKA_ENABLED, Boolean.class, Boolean.TRUE)
                && isMissing(environment, EUREKA_URL)) {
            missing.add(EUREKA_URL + " (EUREKA_URL, or EUREKA_CLIENT_ENABLED=false)");
        }
        if (isUndeclared(environment, GATEWAY_SHARED_SECRET)) {
            missing.add(GATEWAY_SHARED_SECRET + " (" + SECRET_VARIABLE + ")");
        }
        if (!missing.isEmpty()) {
            missing.sort(String::compareTo);
            throw new IllegalStateException("Profile prod cannot start: required "
                    + "settings are missing or blank: " + String.join("; ", missing)
                    + ". prod has no defaults on purpose.");
        }
    }

    /**
     * Tells whether a setting has no usable value: absent, blank, or built on
     * a placeholder that nothing resolves.
     * @param environment the environment to read from
     * @param key the property key
     * @return true when the setting is missing or blank
     */
    private static boolean isMissing(Environment environment, String key) {
        try {
            return !StringUtils.hasText(environment.getProperty(key));
        } catch (IllegalArgumentException unresolvedPlaceholder) {
            return true;
        }
    }

    /**
     * Tells whether nothing defines a setting, so its placeholder cannot be
     * resolved. A blank value counts as declared.
     * @param environment the environment to read from
     * @param key the property key
     * @return true when the setting was never declared
     */
    private static boolean isUndeclared(Environment environment, String key) {
        try {
            return environment.getProperty(key) == null;
        } catch (IllegalArgumentException unresolvedPlaceholder) {
            return true;
        }
    }
}
