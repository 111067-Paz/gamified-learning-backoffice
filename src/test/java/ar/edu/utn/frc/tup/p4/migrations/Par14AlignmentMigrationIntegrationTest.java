package ar.edu.utn.frc.tup.p4.migrations;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs V24 over a PAR-14 that an admin changed with release 1.0.0 (review of PR #171).
 * It migrates to V23, writes the admin value the way the API does (new version plus its
 * history row), and then applies the rest. It has its own container because the shared one in
 * {@link FlywayMigrationsIntegrationTest} is already migrated to the last version.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("V24 renames the PAR-14 key and keeps the values in force")
class Par14AlignmentMigrationIntegrationTest {

    /** Real PostgreSQL instance, same image as the project compose. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    /**
     * Migrates up to V23, leaves PAR-14 as an admin change in version 2, and applies the rest.
     *
     * @throws SQLException if the database is not reachable
     */
    @BeforeAll
    static void migrateWithAdminChange() throws SQLException {
        flyway("23").migrate();
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("UPDATE administration.global_parameter "
                    + "SET value = '{\"promedio\": 8, \"dimension\": 15}'::jsonb, version = 2, "
                    + "updated_by = 'admin@utn', updated_at = CURRENT_TIMESTAMP "
                    + "WHERE param_key = 'PAR-14'");
            statement.executeUpdate("INSERT INTO administration.global_parameter_history "
                    + "(param_key, value, version, reason, updated_by, updated_at) "
                    + "VALUES ('PAR-14', '{\"promedio\": 8, \"dimension\": 15}'::jsonb, 2, "
                    + "'admin change', 'admin@utn', CURRENT_TIMESTAMP)");
        }
        flyway(null).migrate();
    }

    @Test
    @DisplayName("PAR-14 keeps the admin numbers under the average key, as a new version")
    void migrate_v24_keepsAdminValuesUnderAverage() throws SQLException {
        // GIVEN
        String current = "SELECT value = '{\"average\": 8, \"dimension\": 15}'::jsonb AS same_values, "
                + "value ? 'promedio' AS has_old_key, version, updated_by "
                + "FROM administration.global_parameter WHERE param_key = 'PAR-14'";

        // WHEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(current)) {

            // THEN
            assertTrue(resultSet.next(), "PAR-14 must stay seeded");
            assertTrue(resultSet.getBoolean("same_values"), "the admin numbers must survive the rename");
            assertFalse(resultSet.getBoolean("has_old_key"), "the promedio key must be gone");
            assertEquals(3, resultSet.getInt("version"));
            assertEquals("SYSTEM_ALIGN", resultSet.getString("updated_by"));
        }
    }

    @Test
    @DisplayName("PAR-14 records the renamed version in the history")
    void migrate_v24_recordsRenameInTheHistory() throws SQLException {
        // GIVEN
        String history = "SELECT version, reason, value = '{\"average\": 8, \"dimension\": 15}'::jsonb AS same_values "
                + "FROM administration.global_parameter_history WHERE param_key = 'PAR-14' AND version >= 2 "
                + "ORDER BY version";

        // WHEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(history)) {

            // THEN
            assertTrue(resultSet.next(), "the admin change keeps its history row");
            assertEquals(2, resultSet.getInt("version"));
            assertTrue(resultSet.next(), "V24 must record the renamed version");
            assertEquals(3, resultSet.getInt("version"));
            assertEquals("PAR-14 average key (Skill Hub)", resultSet.getString("reason"));
            assertTrue(resultSet.getBoolean("same_values"), "the history row holds the kept numbers");
            assertFalse(resultSet.next(), "V24 records exactly one new version");
        }
    }

    private static Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("administration", "reporting")
                .defaultSchema("administration")
                .locations("classpath:db/migration")
                .target(target == null ? "latest" : target)
                .load();
    }

    private static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
