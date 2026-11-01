package ar.edu.utn.frc.tup.p4.configs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boots the prod profile with the REAL application.properties and application-prod.properties from
 * src/main/resources (not the test copy, and not a hand made environment), so putting a default or a
 * localhost back in them turns these tests red. The variables of a deployment are simulated with plain
 * properties, which feed the same ${...} placeholders. It assumes the shell running the tests does not
 * export SPRING_DATASOURCE_*, DB_*, GATEWAY_* or EUREKA_URL.
 */
class ProdProfileRealConfigTest {

    /** The seven settings prod requires; the keys the failure message must name when none is given. */
    private static final String[] REQUIRED_KEYS = {"spring.datasource.url", "spring.datasource.username",
        "spring.datasource.password", "spring.kafka.bootstrap-servers", "app.integration.gateway.base-url",
        "eureka.client.service-url.defaultZone", "app.security.gateway.shared-secret"};

    /** Context with the guard and the real configuration files of the prod profile. */
    private final ApplicationContextRunner realProd = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(ProdRequiredSettingsConfig.class)
            .withPropertyValues("spring.config.location=optional:file:src/main/resources/",
                    "spring.profiles.active=prod");

    /** The variables a real deployment passes, ready to be added to the runner. */
    private static String[] deploymentVariables() {
        return new String[] {
            "DB_URL=jdbc:postgresql://db:5432/backoffice?currentSchema=administration,reporting",
            "DB_USER=backoffice", "DB_PASSWORD=not-a-real-password",
            "SPRING_KAFKA_BOOTSTRAP_SERVERS=event-bus:29092", "GATEWAY_URL=http://api-gateway:8080",
            "EUREKA_URL=http://eureka:8761/eureka/", "GATEWAY_SHARED_SECRET="};
    }

    @Test
    @DisplayName("The real prod files with no variables at all: the context does not start")
    void realProd_withoutVariables_failsNamingEverySetting() {
        realProd.run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure().getMessage()).contains(REQUIRED_KEYS);
        });
    }

    @Test
    @DisplayName("The real prod files with the variables of a deployment: the context starts")
    void realProd_withDeploymentVariables_starts() {
        realProd.withPropertyValues(deploymentVariables()).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("Each required variable is really required: removing any one fails the startup")
    void realProd_withoutOneVariable_failsNamingOnlyThatSetting() {
        String[][] variableAndSetting = {{"DB_URL=", "spring.datasource.url"},
            {"DB_USER=", "spring.datasource.username"}, {"DB_PASSWORD=", "spring.datasource.password"},
            {"SPRING_KAFKA_BOOTSTRAP_SERVERS=", "spring.kafka.bootstrap-servers"},
            {"GATEWAY_URL=", "app.integration.gateway.base-url"},
            {"EUREKA_URL=", "eureka.client.service-url.defaultZone"}};
        for (String[] pair : variableAndSetting) {
            realProd.withPropertyValues(deploymentVariables()).withPropertyValues(pair[0]).run(context -> {
                assertThat(context).as(pair[0]).hasFailed();
                assertThat(context.getStartupFailure().getMessage()).as(pair[0]).contains(pair[1]);
            });
        }
    }

    @Test
    @DisplayName("GATEWAY_SHARED_SECRET must exist but may be empty (the Gateway sends none)")
    void realProd_sharedSecret_mustExistButMayBeEmpty() {
        String[] withoutSecret = {"DB_URL=jdbc:postgresql://db:5432/backoffice", "DB_USER=backoffice",
            "DB_PASSWORD=not-a-real-password", "SPRING_KAFKA_BOOTSTRAP_SERVERS=event-bus:29092",
            "GATEWAY_URL=http://api-gateway:8080", "EUREKA_URL=http://eureka:8761/eureka/"};

        realProd.withPropertyValues(withoutSecret).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure().getMessage()).contains("app.security.gateway.shared-secret");
        });
        realProd.withPropertyValues(deploymentVariables()).run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("An empty SPRING_DATASOURCE_URL wins over DB_URL, as Spring does, and the message says so")
    void realProd_emptyPrimaryUrl_failsAndExplainsItWinsOverDbUrl() {
        realProd.withPropertyValues(deploymentVariables()).withPropertyValues("SPRING_DATASOURCE_URL=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure().getMessage())
                            .contains("spring.datasource.url", "an empty SPRING_DATASOURCE_URL wins over DB_URL");
                });
    }

    @Test
    @DisplayName("Effective prod values: strict Flyway, no SQL init, no profile in the shared file, no localhost URL")
    void realProd_effectiveValues_areStrictAndFreeOfLocalhost() {
        realProd.withPropertyValues(deploymentVariables()).run(context -> {
            Environment env = context.getEnvironment();
            assertThat(env.getProperty("spring.flyway.out-of-order")).isEqualTo("false");
            assertThat(env.getProperty("spring.flyway.baseline-on-migrate")).isEqualTo("false");
            assertThat(env.getProperty("spring.sql.init.mode")).isEqualTo("never");
            assertThat(env.getProperty("app.url")).isEmpty();
            assertThat(env.getProperty("spring.datasource.url")).doesNotContain("localhost");
            assertThat(env.getProperty("app.integration.gateway.base-url")).doesNotContain("localhost");
            assertThat(env.getProperty("eureka.client.service-url.defaultZone")).doesNotContain("localhost");
            assertThat(env.getProperty("spring.kafka.bootstrap-servers")).doesNotContain("localhost");
        });
    }

    @Test
    @DisplayName("The real dev files keep the Flyway conveniences and a localhost datasource")
    void realDev_keepsItsConveniences() {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.config.location=optional:file:src/main/resources/",
                        "spring.profiles.active=dev")
                .run(context -> {
                    Environment env = context.getEnvironment();
                    assertThat(env.getProperty("spring.flyway.out-of-order")).isEqualTo("true");
                    assertThat(env.getProperty("spring.flyway.baseline-on-migrate")).isEqualTo("true");
                    assertThat(env.getProperty("spring.datasource.url")).contains("localhost");
                });
    }

    @Test
    @DisplayName("The real prod files ingest Roadmap (T10) unless INGESTION_T10_ENABLED is false; dev keeps it off")
    void realProd_roadmapIngestion_onByDefaultAndOffWithFalse() {
        realProd.withPropertyValues(deploymentVariables()).run(context ->
                assertThat(context.getEnvironment().getProperty("ingestion.sources.t10.enabled")).isEqualTo("true"));
        realProd.withPropertyValues(deploymentVariables()).withPropertyValues("INGESTION_T10_ENABLED=false")
                .run(context -> assertThat(context.getEnvironment().getProperty("ingestion.sources.t10.enabled"))
                        .isEqualTo("false"));
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.config.location=optional:file:src/main/resources/",
                        "spring.profiles.active=dev")
                .run(context -> assertThat(context.getEnvironment().getProperty("ingestion.sources.t10.enabled"))
                        .isEqualTo("false"));
    }

    @Test
    @DisplayName("The real prod files ingest the agreed T05 types unless INGESTION_T05_ENABLED is false; dev keeps it off")
    void realProd_practiceIngestion_onWithAgreedTypesAndOffWithFalse() {
        realProd.withPropertyValues(deploymentVariables()).run(context -> {
            Environment env = context.getEnvironment();
            assertThat(env.getProperty("ingestion.sources.t05.enabled")).isEqualTo("true");
            assertThat(env.getProperty("ingestion.sources.t05.event-types"))
                    .isEqualTo("ATTEMPT_FINALIZED,CHALLENGE_CORRECTED,PRACTICAL_CONTENT_PERSISTED");
        });
        realProd.withPropertyValues(deploymentVariables()).withPropertyValues("INGESTION_T05_ENABLED=false")
                .run(context -> assertThat(context.getEnvironment().getProperty("ingestion.sources.t05.enabled"))
                        .isEqualTo("false"));
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withPropertyValues("spring.config.location=optional:file:src/main/resources/",
                        "spring.profiles.active=dev")
                .run(context -> {
                    Environment env = context.getEnvironment();
                    assertThat(env.getProperty("ingestion.sources.t05.enabled")).isEqualTo("false");
                    assertThat(env.getProperty("ingestion.sources.t05.event-types")).isEmpty();
                });
    }
}
