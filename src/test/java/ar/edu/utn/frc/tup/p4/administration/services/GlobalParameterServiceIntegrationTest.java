package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.InstanceOfAssertFactories.MAP;

/**
 * Integration tests of US-01 (global parameters) against a real PostgreSQL (Testcontainers).
 * Flyway runs the real migrations, so the seed, the versioning and the idempotency are exercised
 * end to end through the service. Only PostgreSQL is required: configuration events go through the
 * transactional outbox, so the test does not need Kafka (no jsonKafkaTemplate).
 *
 * <p>The catalog assertions expect the Skill Hub seed of V24 (PR #56): 23 parameters, including
 * PAR-03/06/07/12/24 and the PAR-14 {@code {average, dimension}} shape. V24 must be in
 * {@code develop} before this test runs.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect",
        "spring.flyway.enabled=true",
        "spring.flyway.schemas=administration,reporting",
        "spring.flyway.default-schema=administration"
})
class GlobalParameterServiceIntegrationTest {

    /**
     * PostgreSQL container shared by all the tests of this class.
     */
    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine")
            .withDatabaseName("backoffice_db")
            .withUsername("backoffice")
            .withPassword("backoffice");

    /**
     * Use case port under test.
     */
    private final GlobalParameterService parameterService;

    /**
     * Repository used to verify the persisted state after a change.
     */
    private final GlobalParameterRepository globalParameterRepository;

    /**
     * Constructor injection follows the strict injection standard of the
     * project; JUnit needs the {@code @Autowired} for the SpringExtension.
     *
     * @param parameterService          use case port under test
     * @param globalParameterRepository repository used to verify the persisted state
     */
    @Autowired
    GlobalParameterServiceIntegrationTest(GlobalParameterService parameterService,
                                         GlobalParameterRepository globalParameterRepository) {
        this.parameterService = parameterService;
        this.globalParameterRepository = globalParameterRepository;
    }

    /**
     * Builds a valid update request.
     *
     * @param value new value of the parameter
     * @return the update request
     */
    private UpdateParameterRequestDto request(int value) {
        return UpdateParameterRequestDto.builder()
                .value(value)
                .reason("Adjustment agreed upon in faculty meeting")
                .build();
    }

    /** Jackson used to turn a raw JSON text value into a Map when needed. */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * Normalizes a value read from the JSON column: Hibernate may answer the
     * JSON object or its raw text depending on the dialect, so a JSON text is
     * parsed before the assertions.
     *
     * @param raw the value as the service returned it
     * @return the value, with a JSON text parsed into its structure
     */
    private static Object toObject(Object raw) {
        if (raw instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                try {
                    return OBJECT_MAPPER.readValue(trimmed, Object.class);
                } catch (JsonProcessingException unreadable) {
                    return raw;
                }
            }
        }
        return raw;
    }

    /**
     * Asserts a numeric leaf regardless of its JSON representation: Hibernate
     * may answer Integer, Long, Double or even a numeric String.
     *
     * @param raw the value as the service returned it
     * @param expected the expected number, e.g. "5"
     */
    private static void assertNumeric(Object raw, String expected) {
        assertThat(raw).withFailMessage("expected a numeric leaf, got: %s", raw).isNotNull();
        assertThat(new BigDecimal(String.valueOf(raw))).isEqualByComparingTo(expected);
    }

    /**
     * GET catalog: the seed must expose the 23 parameters of the Skill Hub alignment (V24),
     * including the ones that were once considered external (PAR-03/06/07/12/24).
     */
    @Test
    @DisplayName("The seeded catalog exposes 23 parameters including the Skill Hub PARs")
    void findAll_seededCatalog_returnsTwentyThreeParameters() {
        // GIVEN the Flyway seed ran on the PostgreSQL container

        // WHEN
        List<ParameterResponseDto> catalog = parameterService.findAll();

        // THEN
        assertThat(catalog).hasSize(23);
        assertThat(catalog).extracting(ParameterResponseDto::getKey)
                .contains("PAR-01", "PAR-13", "PAR-03", "PAR-06", "PAR-07", "PAR-12", "PAR-24");
    }

    /**
     * GET PAR-14: after V24 the tolerance uses the Skill Hub average/dimension shape.
     */
    @Test
    @DisplayName("PAR-14 is seeded with the average/dimension shape of Skill Hub")
    void findByKey_toleranceParameter_returnsAverageShape() {
        // GIVEN the migrated seed

        // WHEN
        ParameterResponseDto result = parameterService.findByKey("PAR-14");

        // THEN
        Object value = toObject(result.getValue());
        assertThat(value).asInstanceOf(MAP).containsKeys("average", "dimension");
        Map<?, ?> fields = (Map<?, ?>) value;
        assertNumeric(fields.get("average"), "5");
        assertNumeric(fields.get("dimension"), "10");
    }

    /**
     * GET PAR-12: after V24 the lives are seeded with the Skill Hub initialLives/maxLives shape.
     */
    @Test
    @DisplayName("PAR-12 is seeded with the initialLives/maxLives shape of Skill Hub")
    void findByKey_livesParameter_returnsInitialAndMaxLivesShape() {
        // GIVEN the migrated seed

        // WHEN
        ParameterResponseDto result = parameterService.findByKey("PAR-12");

        // THEN
        Object value = toObject(result.getValue());
        assertThat(value).asInstanceOf(MAP).containsKeys("initialLives", "maxLives");
        Map<?, ?> fields = (Map<?, ?>) value;
        assertNumeric(fields.get("initialLives"), "3");
        assertNumeric(fields.get("maxLives"), "3");
    }

    /**
     * GET one parameter: PAR-16 is untouched by the update tests, so its seed value remains stable.
     */
    @Test
    @DisplayName("findByKey PAR-16 returns its seeded value and version 1")
    void findByKey_existingParameter_returnsItsValueAndVersion() {
        // GIVEN a seeded parameter

        // WHEN
        ParameterResponseDto result = parameterService.findByKey("PAR-16");

        // THEN
        assertThat(result.getKey()).isEqualTo("PAR-16");
        assertNumeric(result.getValue(), "5");
        assertThat(result.getVersion()).isEqualTo(1);
    }

    /**
     * PUT PAR-13: the version is incremented and the change is persisted.
     */
    @Test
    @DisplayName("update PAR-13 increments the version and persists the new value")
    void update_validRequest_incrementsVersionAndPersists() {
        // GIVEN a seeded parameter and its current version
        String idempotencyKey = "idem-us-01-inc-" + UUID.randomUUID();
        ParameterResponseDto before = parameterService.findByKey("PAR-13");

        // WHEN an ADMIN updates PAR-13 with a valid request
        ParameterResponseDto result = parameterService.update("PAR-13", request(5), idempotencyKey,
                "usr-admin-8831");

        // THEN the version is incremented and the change is persisted
        assertThat(result.getKey()).isEqualTo("PAR-13");
        assertNumeric(result.getValue(), "5");
        assertThat(result.getVersion()).isEqualTo(before.getVersion() + 1);

        GlobalParameter persisted = globalParameterRepository.findByParamKey("PAR-13").orElseThrow();
        assertThat(persisted.getVersion()).isEqualTo(result.getVersion());
        assertThat(persisted.getUpdatedBy()).isEqualTo("usr-admin-8831");
        assertThat(persisted.getUpdatedAt()).isNotNull();
    }

    /**
     * PUT with the same Idempotency-Key must return the cached result without a new version.
     */
    @Test
    @DisplayName("update with the same Idempotency-Key does not create another version")
    void update_sameIdempotencyKey_returnsCachedResultWithoutNewVersion() {
        // GIVEN an update already performed with an Idempotency-Key
        String idempotencyKey = "idem-us-01-cache-" + UUID.randomUUID();
        ParameterResponseDto initial = parameterService.update("PAR-13", request(5), idempotencyKey,
                "usr-admin-8831");

        // WHEN the same key is replayed
        ParameterResponseDto cached = parameterService.update("PAR-13", request(5), idempotencyKey,
                "usr-admin-8831");

        // THEN the cached result is returned without a new version
        assertThat(cached.getKey()).isEqualTo("PAR-13");
        assertNumeric(cached.getValue(), "5");
        assertThat(cached.getVersion()).isEqualTo(initial.getVersion());
    }

    /**
     * PUT with a value out of range must be rejected by the domain validation.
     */
    @Test
    @DisplayName("update PAR-13 with value 0 throws InvalidParameterValueException")
    void update_outOfRangeValue_throwsInvalidParameterValueException() {
        // GIVEN an invalid value for a positive-integer parameter

        // WHEN an update with the invalid value is attempted
        Throwable thrown = catchThrowable(() -> parameterService.update("PAR-13", request(0),
                "idem-us-01-invalid-" + UUID.randomUUID(), "usr-admin-8831"));

        // THEN the domain validation rejects the value
        assertThat(thrown)
                .isInstanceOf(InvalidParameterValueException.class)
                .hasMessageContaining("must be an integer greater than 0");
    }

    /**
     * GET of an unknown key must throw ParameterNotFoundException.
     */
    @Test
    @DisplayName("findByKey of an unknown key throws ParameterNotFoundException")
    void findByKey_unknownKey_throwsParameterNotFoundException() {
        // GIVEN a key that does not exist in the registry

        // WHEN the registry is queried for it
        Throwable thrown = catchThrowable(() -> parameterService.findByKey("PAR-99"));

        // THEN a ParameterNotFoundException is raised
        assertThat(thrown)
                .isInstanceOf(ParameterNotFoundException.class)
                .hasMessageContaining("Parameter not found with key: PAR-99");
    }
}
