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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the real Flyway migrations against a real PostgreSQL. The unit test context uses H2
 * with Flyway disabled, so this is the only test that proves the SQL scripts are valid.
 * It uses the Flyway API directly (no Spring context), so it does not depend on Kafka.
 */
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Integration tests for the Flyway migrations on PostgreSQL")
class FlywayMigrationsIntegrationTest {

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
    @DisplayName("Every migration applies on an empty database, up to V18")
    void migrate_onEmptyDatabase_appliesEveryMigrationUpToV18() {
        // GIVEN / WHEN: migrated in @BeforeAll

        // THEN
        assertTrue(migrateResult.success);
        assertEquals("18", migrateResult.targetSchemaVersion);
    }

    @Test
    @DisplayName("V18 updates source contracts to canonical topics")
    void migrate_v18_updatesSourceContractTopics() throws SQLException {
        // GIVEN
        String sql = "SELECT source_team, topic FROM reporting.source_contract "
                + "WHERE source_team IN ('T02', 'T03', 'T08')";

        // WHEN / THEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            Map<String, String> topics = new HashMap<>();
            while (resultSet.next()) {
                topics.put(resultSet.getString("source_team"), resultSet.getString("topic"));
            }
            assertEquals("courses.events", topics.get("T02"));
            assertEquals("challenges.events", topics.get("T03"));
            assertEquals("accounting.events", topics.get("T08"));
        }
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
    @DisplayName("The Backoffice schema holds no LLM tables: LLM governance belongs to T07")
    void migrate_allMigrations_createNoLlmTables() throws SQLException {
        // GIVEN
        String sql = "SELECT count(*) FROM information_schema.tables WHERE table_schema = "
                + "'administration' AND (table_name LIKE 'llm%' OR table_name LIKE 'golden%')";

        // WHEN / THEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            assertEquals(0, resultSet.getInt(1));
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
