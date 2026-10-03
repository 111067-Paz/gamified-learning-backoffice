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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Row level security of V28 on the survey summary, on a real PostgreSQL
 * (HU13). Reads are made the way PostgresTenantContext sets them up: the
 * course of the scope and the backoffice_rls role, for one transaction. The
 * container user is a superuser, like the compose one, so it also shows why
 * report reads switch role.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Integration tests for the survey summary row level security (V28)")
class SurveySummaryRlsIntegrationTest {

    /** Role created by V20 for report reads. */
    private static final String RLS_ROLE = "backoffice_rls";

    /** Real PostgreSQL instance, same image as the project compose. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    /**
     * Migrates and loads two courses: A with two surveys, B with one.
     *
     * @throws SQLException when the data cannot be loaded
     */
    @BeforeAll
    static void migrateAndLoad() throws SQLException {
        Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("administration", "reporting")
                .defaultSchema("administration")
                .locations("classpath:db/migration")
                .load()
                .migrate();
        try (Connection connection = openConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO reporting.survey_summary (course_id, dimension, five_stars) "
                    + "VALUES ('A', 'COURSE', 5), ('A', 'CONTENT', 4), ('B', 'COURSE', 3)");
        }
    }

    private static Connection openConnection() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    /**
     * Counts the survey rows a report transaction sees.
     */
    private static int visibleRows(String course, String role, String filter) throws SQLException {
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement context = connection.prepareStatement(
                    "select set_config('app.current_course', ?, true), set_config('role', ?, true)")) {
                context.setString(1, course);
                context.setString(2, role);
                context.executeQuery().close();
            }
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(
                         "SELECT count(*) FROM reporting.survey_summary" + filter)) {
                resultSet.next();
                return resultSet.getInt(1);
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    @DisplayName("A course scope sees only the surveys of that course")
    void rls_courseScope_seesOnlyItsSurveys() throws SQLException {
        // GIVEN: the rows loaded for courses A and B

        // WHEN
        int courseA = visibleRows("A", RLS_ROLE, "");
        int courseB = visibleRows("B", RLS_ROLE, "");

        // THEN
        assertEquals(2, courseA);
        assertEquals(1, courseB);
    }

    @Test
    @DisplayName("Filtering by a foreign course inside a course scope returns nothing")
    void rls_courseScopeQueryingForeignCourse_returnsNothing() throws SQLException {
        // GIVEN: the scope of course A

        // WHEN
        int leaked = visibleRows("A", RLS_ROLE, " WHERE course_id = 'B'");

        // THEN
        assertEquals(0, leaked);
    }

    @Test
    @DisplayName("The platform scope (ADMIN) sees the surveys of every course")
    void rls_allScope_seesEveryCourse() throws SQLException {
        // GIVEN: the platform scope

        // WHEN
        int all = visibleRows("ALL", RLS_ROLE, "");

        // THEN
        assertEquals(3, all);
    }

    @Test
    @DisplayName("Without a course the role sees nothing: fail-closed")
    void rls_noCourse_seesNothing() throws SQLException {
        // GIVEN: an empty course in the transaction

        // WHEN
        int none = visibleRows("", RLS_ROLE, "");

        // THEN
        assertEquals(0, none);
    }

    @Test
    @DisplayName("A superuser without the role bypasses RLS: that is why reads switch role")
    void rls_superuserWithoutRole_bypassesThePolicy() throws SQLException {
        // GIVEN: the same course scope, but the role is left as the connecting superuser

        // WHEN
        int bypassed = visibleRows("A", POSTGRES.getUsername(), "");

        // THEN
        assertEquals(3, bypassed);
    }

    @Test
    @DisplayName("The reading role can only read: it cannot write a survey")
    void rls_readingRole_cannotWrite() throws SQLException {
        // GIVEN: a transaction in the platform scope with the reading role
        try (Connection connection = openConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement context = connection.prepareStatement(
                    "select set_config('app.current_course', 'ALL', true), set_config('role', ?, true)")) {
                context.setString(1, RLS_ROLE);
                context.executeQuery().close();
            }
            try (Statement statement = connection.createStatement()) {

                // WHEN
                SQLException failure = assertThrows(SQLException.class, () -> statement.executeUpdate(
                        "INSERT INTO reporting.survey_summary (course_id, dimension) VALUES ('Z', 'COURSE')"));

                // THEN
                assertTrue(failure.getMessage().contains("permission denied"), failure.getMessage());
            } finally {
                connection.rollback();
            }
        }
    }
}
