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
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for the V40 pending index and the V52 verified binding on PostgreSQL.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Integration tests for V40/V52 git installation flow on PostgreSQL")
class GitInstallationFlowMigrationIntegrationTest {

    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHECK_VIOLATION = "23514";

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
    @DisplayName("V40 creates unique partial index uq_git_installation_flow_pending on pending flows")
    void migrate_v40_createsPartialUniqueIndex() throws SQLException {
        // GIVEN
        String sql = "SELECT indexname, indexdef FROM pg_indexes "
                + "WHERE schemaname = 'administration' AND tablename = 'git_installation_flow' "
                + "AND indexname = 'uq_git_installation_flow_pending'";

        // WHEN / THEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertTrue(resultSet.next(), "Missing index administration.uq_git_installation_flow_pending");
            String definition = resultSet.getString("indexdef");
            assertTrue(definition.contains("UNIQUE INDEX"), "Index must be unique");
            assertTrue(definition.contains("consumed_at IS NULL"), "Index must be partial on pending");
        }
    }

    @Test
    @DisplayName("Two simultaneous pending flows on the same scope violate the unique index")
    void insert_twoPendingFlows_violatesPartialUniqueIndex() throws SQLException {
        // GIVEN
        String sql = "INSERT INTO administration.git_installation_flow "
                + "(id, integration_scope, requested_organization, state_hash, requested_by, expires_at) "
                + "VALUES (?, 'GLOBAL_REPOSITORY', 'org-test', ?, 'admin', CURRENT_TIMESTAMP + INTERVAL '15 minutes')";

        // WHEN / THEN
        try (Connection connection = openConnection()) {
            try (PreparedStatement first = connection.prepareStatement(sql)) {
                first.setObject(1, UUID.randomUUID());
                first.setString(2, "state-hash-1");
                assertEquals(1, first.executeUpdate());
            }

            try (PreparedStatement second = connection.prepareStatement(sql)) {
                second.setObject(1, UUID.randomUUID());
                second.setString(2, "state-hash-2");
                SQLException violation = assertThrows(SQLException.class, second::executeUpdate);
                assertEquals(UNIQUE_VIOLATION, violation.getSQLState(), "Pending scope must be unique");
            } finally {
                try (Statement cleanup = connection.createStatement()) {
                    cleanup.executeUpdate("DELETE FROM administration.git_installation_flow");
                }
            }
        }
    }

    @Test
    @DisplayName("Concurrent insertions on PostgreSQL yield exactly one winner and one unique violation")
    void insert_concurrentPendingFlows_exactlyOneSucceeds() throws Exception {
        // GIVEN
        String sql = "INSERT INTO administration.git_installation_flow "
                + "(id, integration_scope, requested_organization, state_hash, requested_by, expires_at) "
                + "VALUES (?, 'GLOBAL_REPOSITORY', 'org-test', ?, 'admin', CURRENT_TIMESTAMP + INTERVAL '15 minutes')";

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> task1 = () -> {
                try (Connection conn = openConnection();
                     PreparedStatement stmt = conn.prepareStatement(sql)) {
                    stmt.setObject(1, UUID.randomUUID());
                    stmt.setString(2, "concurrent-state-hash-1");
                    return stmt.executeUpdate();
                }
            };
            Callable<Integer> task2 = () -> {
                try (Connection conn = openConnection();
                     PreparedStatement stmt = conn.prepareStatement(sql)) {
                    stmt.setObject(1, UUID.randomUUID());
                    stmt.setString(2, "concurrent-state-hash-2");
                    return stmt.executeUpdate();
                }
            };

            List<Callable<Integer>> tasks = new ArrayList<>();
            tasks.add(task1);
            tasks.add(task2);

            // WHEN
            List<Future<Integer>> futures = executor.invokeAll(tasks);

            // THEN
            int successCount = 0;
            int conflictCount = 0;
            for (Future<Integer> future : futures) {
                try {
                    int rows = future.get();
                    if (rows == 1) {
                        successCount++;
                    }
                } catch (ExecutionException ex) {
                    if (ex.getCause() instanceof SQLException sqlEx
                            && UNIQUE_VIOLATION.equals(sqlEx.getSQLState())) {
                        conflictCount++;
                    } else {
                        throw ex;
                    }
                }
            }

            assertEquals(1, successCount, "Exactly one concurrent insert must succeed");
            assertEquals(1, conflictCount, "The other concurrent insert must fail with 23505");
        } finally {
            executor.shutdown();
            try (Connection conn = openConnection();
                 Statement cleanup = conn.createStatement()) {
                cleanup.executeUpdate("DELETE FROM administration.git_installation_flow");
            }
        }
    }

    @Test
    @DisplayName("V52 allows a null legacy organization and binds a positive verification id")
    void migrate_v52_allowsNullOrganizationAndBindsVerificationId() throws SQLException {
        // GIVEN
        String columnsSql = "SELECT column_name, data_type, is_nullable FROM information_schema.columns "
                + "WHERE table_schema = 'administration' AND table_name = 'git_installation_flow' "
                + "AND column_name IN ('requested_organization', 'verification_installation_id') "
                + "ORDER BY column_name";
        String insertSql = "INSERT INTO administration.git_installation_flow "
                + "(id, integration_scope, requested_organization, state_hash, requested_by, expires_at, "
                + "verification_installation_id) "
                + "VALUES (?, 'GLOBAL_REPOSITORY', NULL, ?, 'admin', "
                + "CURRENT_TIMESTAMP + INTERVAL '15 minutes', ?)";

        // WHEN / THEN
        try (Connection connection = openConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery(columnsSql)) {
                assertTrue(resultSet.next(), "requested_organization must exist");
                assertEquals("requested_organization", resultSet.getString("column_name"));
                assertEquals("YES", resultSet.getString("is_nullable"), "V52 must drop the NOT NULL");
                assertTrue(resultSet.next(), "verification_installation_id must exist");
                assertEquals("verification_installation_id", resultSet.getString("column_name"));
                assertEquals("bigint", resultSet.getString("data_type"));
                assertEquals("YES", resultSet.getString("is_nullable"));
            }
            try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
                insert.setObject(1, UUID.randomUUID());
                insert.setString(2, "v52-state-hash-1");
                insert.setLong(3, 42L);
                assertEquals(1, insert.executeUpdate());
            }
            try (PreparedStatement invalid = connection.prepareStatement(insertSql)) {
                invalid.setObject(1, UUID.randomUUID());
                invalid.setString(2, "v52-state-hash-2");
                invalid.setLong(3, 0L);
                SQLException violation = assertThrows(SQLException.class, invalid::executeUpdate);
                assertEquals(CHECK_VIOLATION, violation.getSQLState(), "The verification id must be positive");
            } finally {
                try (Statement cleanup = connection.createStatement()) {
                    cleanup.executeUpdate("DELETE FROM administration.git_installation_flow");
                }
            }
        }
    }

    private static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
