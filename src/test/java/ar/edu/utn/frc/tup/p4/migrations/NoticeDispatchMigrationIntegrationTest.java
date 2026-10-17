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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for the V38 notice_dispatch migration on PostgreSQL.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Integration tests for V38 notice dispatch on PostgreSQL")
class NoticeDispatchMigrationIntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @BeforeAll
    static void migrate() {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("administration", "reporting")
                .defaultSchema("administration")
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    @Test
    @DisplayName("V38 creates notice_dispatch table with all expected columns")
    void migrate_v38_tableHasExpectedColumns() throws SQLException {
        // GIVEN
        String sql = "SELECT column_name, character_maximum_length FROM information_schema.columns "
                + "WHERE table_schema = 'reporting' AND table_name = 'notice_dispatch' "
                + "ORDER BY ordinal_position";
        List<String> names = new ArrayList<>();
        int idempotencyKeyLength = 0;

        // WHEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            while (resultSet.next()) {
                String name = resultSet.getString(1);
                names.add(name);
                if ("idempotency_key".equals(name)) {
                    idempotencyKeyLength = resultSet.getInt(2);
                }
            }
        }

        // THEN
        assertEquals(List.of("id", "idempotency_key", "course_id", "student_id", "reason",
                "requested_by", "created_at"), names);
        assertEquals(200, idempotencyKeyLength);
    }

    @Test
    @DisplayName("V38 enforces unique constraint on idempotency_key")
    void insert_duplicateIdempotencyKey_violatesUniqueConstraint() throws SQLException {
        // GIVEN
        String key = "unique-key-" + UUID.randomUUID();
        String insert1 = "INSERT INTO reporting.notice_dispatch "
                + "(id, idempotency_key, course_id, student_id, reason, requested_by, created_at) "
                + "VALUES ('" + UUID.randomUUID() + "', '" + key + "', 'COH-1', '"
                + UUID.randomUUID() + "', 'Reason 1', 'user-1', NOW())";
        String insert2 = "INSERT INTO reporting.notice_dispatch "
                + "(id, idempotency_key, course_id, student_id, reason, requested_by, created_at) "
                + "VALUES ('" + UUID.randomUUID() + "', '" + key + "', 'COH-1', '"
                + UUID.randomUUID() + "', 'Reason 2', 'user-1', NOW())";

        // WHEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(insert1);
        }

        // THEN
        SQLException sqlException = assertThrows(SQLException.class, () -> {
            try (Connection connection = openConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute(insert2);
            }
        });
        assertEquals(UNIQUE_VIOLATION, sqlException.getSQLState());
    }

    private static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
