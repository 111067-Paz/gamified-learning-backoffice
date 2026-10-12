package ar.edu.utn.frc.tup.p4.configs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.env.PropertySourcesPropertyResolver;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests of the service client placeholders of the main application.properties:
 * the platform template and its Vault Agent provide APP_CLIENT_ID and
 * APP_CLIENT_SECRET, and SERVICE_CLIENT_ID and SERVICE_CLIENT_SECRET win when
 * set. The test resources replace that file, so it is read from disk.
 */
@Tag("unit")
class ServiceClientPlaceholdersTest {

    private static final Path MAIN_PROPERTIES = Path.of("src", "main", "resources", "application.properties");

    private static final String CLIENT_ID = "app.integration.service-client.client-id";

    private static final String CLIENT_SECRET = "app.integration.service-client.client-secret";

    @Test
    @DisplayName("The secret the platform renders as APP_CLIENT_SECRET reaches the service client")
    void clientSecret_onlyAppClientSecret_isUsed() throws IOException {
        // GIVEN
        Map<String, Object> environment = Map.of("APP_CLIENT_SECRET", "platform-secret");

        // WHEN
        String secret = resolve(CLIENT_SECRET, environment);

        // THEN
        assertEquals("platform-secret", secret);
    }

    @Test
    @DisplayName("SERVICE_CLIENT_SECRET wins over APP_CLIENT_SECRET when both are set")
    void clientSecret_bothNamesSet_serviceClientSecretWins() throws IOException {
        // GIVEN
        Map<String, Object> environment = Map.of(
                "SERVICE_CLIENT_SECRET", "own-secret",
                "APP_CLIENT_SECRET", "platform-secret");

        // WHEN
        String secret = resolve(CLIENT_SECRET, environment);

        // THEN
        assertEquals("own-secret", secret);
    }

    @Test
    @DisplayName("Without either name the secret stays empty, so the clients are not provisioned")
    void clientSecret_noNameSet_isEmpty() throws IOException {
        // WHEN
        String secret = resolve(CLIENT_SECRET, Map.of());

        // THEN
        assertEquals("", secret);
    }

    @Test
    @DisplayName("The client id falls back to APP_CLIENT_ID and then to backoffice-service")
    void clientId_fallbacks_resolveInOrder() throws IOException {
        // WHEN
        String fromPlatform = resolve(CLIENT_ID, Map.of("APP_CLIENT_ID", "platform-id"));
        String byDefault = resolve(CLIENT_ID, Map.of());
        String own = resolve(CLIENT_ID, Map.of("SERVICE_CLIENT_ID", "own-id", "APP_CLIENT_ID", "platform-id"));

        // THEN
        assertEquals("platform-id", fromPlatform);
        assertEquals("backoffice-service", byDefault);
        assertEquals("own-id", own);
    }

    private static String resolve(String key, Map<String, Object> environment) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(MAIN_PROPERTIES, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        MutablePropertySources sources = new MutablePropertySources();
        sources.addFirst(new PropertiesPropertySource("application", properties));
        sources.addFirst(new MapPropertySource("environment", environment));
        return new PropertySourcesPropertyResolver(sources).getProperty(key);
    }
}
