package ar.edu.utn.frc.tup.p4.migrations;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the real Flyway migrations against a real PostgreSQL. The unit test context uses H2
 * with Flyway disabled, so this is the only test that proves the SQL scripts are valid.
 * It uses the Flyway API directly (no Spring context), so it does not depend on Kafka.
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Integration tests for the Flyway migrations on PostgreSQL")
class FlywayMigrationsIntegrationTest {

    /** Tables created by V10 for the LLM governance and golden set slices. */
    private static final List<String> V10_TABLES = List.of(
            "llm_provider", "llm_model", "golden_set_case", "golden_set_run", "golden_set_run_result");

    /** Real PostgreSQL instance, same image as the project compose. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    /** Result of migrating the empty database once for the whole class. */
    private static MigrateResult migrateResult;

    /**
     * Applies every migration with the same schemas as the application configuration.
     */
    @BeforeAll
    static void migrate() {
        migrateResult = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("administration", "reporting")
                .defaultSchema("administration")
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    @Test
    @DisplayName("Every migration applies on an empty database, up to V17")
    void migrate_onEmptyDatabase_appliesEveryMigrationUpToV17() {
        // GIVEN / WHEN: migrated in @BeforeAll

        // THEN
        assertTrue(migrateResult.success);
        assertEquals("17", migrateResult.targetSchemaVersion);
    }

    @Test
    @DisplayName("V17 adds the nullable topic column to the outbox")
    void migrate_v17_addsNullableTopicColumnToOutbox() throws SQLException {
        // GIVEN
        String sql = "SELECT is_nullable FROM information_schema.columns WHERE table_schema = "
                + "'administration' AND table_name = 'outbox_message' AND column_name = 'topic'";

        // WHEN / THEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertTrue(resultSet.next(), "Missing column administration.outbox_message.topic");
            assertEquals("YES", resultSet.getString(1));
        }
    }

    @Test
    @DisplayName("V10 creates the five LLM and golden set tables in the administration schema")
    void migrate_v10_createsLlmAndGoldenSetTables() throws SQLException {
        // GIVEN
        String sql = "SELECT count(*) FROM information_schema.tables "
                + "WHERE table_schema = 'administration' AND table_name = ?";

        // WHEN / THEN
        try (Connection connection = openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            for (String table : V10_TABLES) {
                statement.setString(1, table);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    assertEquals(1, resultSet.getInt(1), "Missing table administration." + table);
                }
            }
        }
    }

    @Test
    @DisplayName("A golden set case with a reference score above 100 is rejected")
    void insertGoldenSetCase_withReferenceScoreAbove100_isRejectedByCheckConstraint() throws SQLException {
        // GIVEN
        String sql = "INSERT INTO administration.golden_set_case (code, prompt, reference_score) "
                + "VALUES ('GS-OUT', 'prompt', 100.01)";

        // WHEN / THEN
        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            assertThrows(SQLException.class, () -> statement.executeUpdate(sql));
        }
    }

    @Test
    @DisplayName("A model that points to an unknown provider is rejected")
    void insertLlmModel_withUnknownProvider_isRejectedByForeignKey() throws SQLException {
        // GIVEN
        String sql = "INSERT INTO administration.llm_model (provider_id, model_name, model_version, "
                + "llm_function, temperature, max_tokens, status) "
                + "VALUES ('" + UUID.randomUUID() + "', 'model', 'v1', 'EVALUATOR', 0.20, 800, 'PENDING_REVIEW')";

        // WHEN / THEN
        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            assertThrows(SQLException.class, () -> statement.executeUpdate(sql));
        }
    }

    @Test
    @DisplayName("The same provider, model, version and function cannot be registered twice")
    void insertLlmModel_duplicated_isRejectedByUniqueConstraint() throws SQLException {
        // GIVEN
        UUID providerId = UUID.randomUUID();
        String provider = "INSERT INTO administration.llm_provider (id, name, api_key_ciphertext, "
                + "api_key_last4, status) VALUES ('" + providerId + "', 'provider-dup', 'cipher', 'abcd', 'ACTIVE')";
        String model = "INSERT INTO administration.llm_model (provider_id, model_name, model_version, "
                + "llm_function, temperature, max_tokens, status) "
                + "VALUES ('" + providerId + "', 'model', 'v1', 'EVALUATOR', 0.20, 800, 'PENDING_REVIEW')";

        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate(provider);
            statement.executeUpdate(model);

            // WHEN / THEN
            assertThrows(SQLException.class, () -> statement.executeUpdate(model));
        }
    }

    /**
     * Opens a JDBC connection to the migrated container.
     *
     * @return an open connection
     * @throws SQLException if the database is not reachable
     */
    private static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
