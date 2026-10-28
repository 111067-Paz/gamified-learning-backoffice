package ar.edu.utn.frc.tup.p4.migrations;

import org.flywaydb.core.Flyway;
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

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Upgrades a database that ran V151 with historical reporting rows and checks that V152
 * registers their courses for TUP without inserting course_organization by hand.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Integration tests for the V152 course_organization backfill")
class CourseOrganizationBackfillMigrationIntegrationTest {

    private static final String TUP = "00000000-0000-4000-8000-000000000001";

    private static final String OTHER = "00000000-0000-4000-8000-0000000000aa";

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @Test
    @DisplayName("V152 registers the historical TUP courses once and leaves other organizations alone")
    void migrate_v152_registersHistoricalCoursesIdempotently() throws SQLException {
        // GIVEN: a database at V151 holding roster, summary and survey rows of two courses
        flyway("151").migrate();
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute("SELECT set_config('app.current_organization', 'SYSTEM', false)");
            statement.executeUpdate("INSERT INTO reporting.cohort_roster (course_id, student_id) "
                    + "VALUES ('C-ROSTER', 's1')");
            statement.executeUpdate("INSERT INTO reporting.student_activity_summary (course_id, student_id) "
                    + "VALUES ('C-SUMMARY', 's2')");
            statement.executeUpdate("INSERT INTO reporting.cohort_roster (course_id, student_id, organization_id) "
                    + "VALUES ('C-OTHER-ORG', 's3', '" + OTHER + "')");
        }

        // WHEN: V152 runs, then the database is migrated again
        flyway(null).migrate();
        flyway(null).migrate();

        // THEN
        List<String> registered = new ArrayList<>();
        try (Connection connection = open(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT course_id FROM reporting.course_organization "
                     + "WHERE organization_id = '" + TUP + "' ORDER BY course_id")) {
            while (rows.next()) {
                registered.add(rows.getString(1));
            }
        }
        assertEquals(List.of("C-ROSTER", "C-SUMMARY"), registered);
    }

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .schemas("administration", "reporting")
                .defaultSchema("administration")
                .locations("classpath:db/migration")
                .target(target == null ? "latest" : target)
                .load();
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
