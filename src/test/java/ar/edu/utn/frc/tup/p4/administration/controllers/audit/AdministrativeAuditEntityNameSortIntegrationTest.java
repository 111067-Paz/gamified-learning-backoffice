package ar.edu.utn.frc.tup.p4.administration.controllers.audit;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /audit?sort=entity_name on real PostgreSQL: the name each row shows (the organization's own
 * definition, else the catalogue's name, else the key) orders the WHOLE history in the database
 * before it is paged, so the order holds across pages.
 */
@SpringBootTest(properties = {
        "app.api.private-path=/api/backoffice",
        "app.api.public-path=/api/backoffice/public"})
@Testcontainers(disabledWithoutDocker = true)
@Tag("integration")
@DisplayName("GET /audit sorted by entity_name on PostgreSQL")
class AdministrativeAuditEntityNameSortIntegrationTest {

    private static final String AUDIT = "/api/backoffice/audit";
    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0, 0);

    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JdbcTemplate jdbc;

    private MockMvc mvc;

    @DynamicPropertySource
    static void properties(final DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
        registry.add("reporting.projection.enabled", () -> "false");
    }

    /**
     * Six parameters, two versions each. The names they show are, in order: Alpha def (own definition),
     * Bravo global (catalogue), Charlie def, Delta def, Echo global (catalogue) and orphan.key (the key, as
     * there is no definition and no catalogue entry). The instants are shuffled on purpose, so the default
     * newest-first order differs from the name order in both directions.
     */
    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        jdbc.update("DELETE FROM administration.organization_parameter_history");
        jdbc.update("DELETE FROM administration.organization_parameter_definition");
        jdbc.update("UPDATE administration.global_parameter SET name = 'Bravo global' WHERE param_key = 'PAR-01'");
        jdbc.update("UPDATE administration.global_parameter SET name = 'Echo global' WHERE param_key = 'PAR-02'");
        final UUID otherOrganization = UUID.randomUUID();
        define(TestOrganizations.ORGANIZATION_ID, "custom.a", "Alpha def");
        define(TestOrganizations.ORGANIZATION_ID, "custom.c", "Charlie def");
        define(TestOrganizations.ORGANIZATION_ID, "custom.d", "Delta def");
        // Another organization names the same key differently: it must not move the rows of this one.
        define(otherOrganization, "custom.a", "Zzz other organization");
        insertVersion(otherOrganization, "custom.a", 1, BASE);
        record(TestOrganizations.ORGANIZATION_ID, "custom.d", 0);
        record(TestOrganizations.ORGANIZATION_ID, "orphan.key", 1);
        record(TestOrganizations.ORGANIZATION_ID, "custom.a", 2);
        record(TestOrganizations.ORGANIZATION_ID, "PAR-02", 3);
        record(TestOrganizations.ORGANIZATION_ID, "custom.c", 4);
        record(TestOrganizations.ORGANIZATION_ID, "PAR-01", 5);
    }

    private void define(final UUID organization, final String key, final String name) {
        jdbc.update("INSERT INTO administration.organization_parameter_definition "
                + "(organization_id, param_key, name, owner_microservice, parameter_type, value_type, "
                + "default_value, status, origin, created_at, created_by) "
                + "VALUES (?, ?, ?, 'backoffice-service', 'COURSE', 'INTEGER', '1'::jsonb, 'ACTIVE', 'MANUAL', "
                + "now(), 'test')", organization, key, name);
    }

    /** Records versions 1 and 2 of a key; the second one is a minute newer than the first. */
    private void record(final UUID organization, final String key, final int slot) {
        insertVersion(organization, key, 1, BASE.plusMinutes(slot * 2L));
        insertVersion(organization, key, 2, BASE.plusMinutes(slot * 2L + 1));
    }

    private void insertVersion(final UUID organization, final String key, final int version,
                               final LocalDateTime at) {
        jdbc.update("INSERT INTO administration.organization_parameter_history "
                + "(organization_id, param_key, value, version, reason, updated_by, updated_at) "
                + "VALUES (?, ?, ?::jsonb, ?, 'change', 'usr-admin', ?)",
                organization, key, String.valueOf(version * 10), version, Timestamp.valueOf(at));
    }

    /**
     * Asks only for the change history: the seeded definitions exist to give the rows their names, and
     * without the filter /audit would also list their creations (PARAMETER_DEFINITION_CREATED).
     */
    private MockHttpServletRequestBuilder admin(final String query) {
        return get(AUDIT + "?" + query).param("eventType", AuditActions.PARAMETER_CHANGED)
                .header("X-User-Id", "10dc1588-56c6-5905-9cc9-66d0f50e3312")
                .header(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString())
                .header("X-User-Roles", "ADMIN").header("X-Principal-Type", "user");
    }

    /** Reads one page as key#version, the version being the new value divided by ten. */
    private List<String> page(final String query) throws Exception {
        final String body = mvc.perform(admin(query)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        final List<String> keys = JsonPath.read(body, "$.items[*].entity_key");
        final List<Number> values = JsonPath.read(body, "$.items[*].new_value");
        final List<String> rows = new ArrayList<>();
        for (int index = 0; index < keys.size(); index++) {
            rows.add(keys.get(index) + "#" + values.get(index).intValue() / 10);
        }
        return rows;
    }

    @Test
    @DisplayName("ascending orders the whole history by the shown name across three pages")
    void findAuditEvents_entityNameAsc_ordersTheWholeHistoryAcrossPages() throws Exception {
        // GIVEN / WHEN
        final List<String> first = page("sort=entity_name,asc&limit=5&offset=0");
        final List<String> second = page("sort=entity_name,asc&limit=5&offset=5");
        final List<String> third = page("sort=entity_name,asc&limit=5&offset=10");

        // THEN the name decides the group; inside it the newest change comes first
        assertEquals(List.of("custom.a#2", "custom.a#1", "PAR-01#2", "PAR-01#1", "custom.c#2"), first);
        assertEquals(List.of("custom.c#1", "custom.d#2", "custom.d#1", "PAR-02#2", "PAR-02#1"), second);
        assertEquals(List.of("orphan.key#2", "orphan.key#1"), third);
    }

    @Test
    @DisplayName("descending reverses the groups and keeps the newest change first inside each")
    void findAuditEvents_entityNameDesc_reversesTheGroupsAcrossPages() throws Exception {
        // GIVEN / WHEN
        final List<String> first = page("sort=ENTITY_NAME,DESC&limit=5&offset=0");
        final List<String> second = page("sort=entity_name,desc&limit=5&offset=5");
        final List<String> third = page("sort=entity_name,desc&limit=5&offset=10");

        // THEN
        assertEquals(List.of("orphan.key#2", "orphan.key#1", "PAR-02#2", "PAR-02#1", "custom.d#2"), first);
        assertEquals(List.of("custom.d#1", "custom.c#2", "custom.c#1", "PAR-01#2", "PAR-01#1"), second);
        assertEquals(List.of("custom.a#2", "custom.a#1"), third);
    }

    @Test
    @DisplayName("a field without direction is ascending")
    void findAuditEvents_entityNameWithoutDirection_isAscending() throws Exception {
        // GIVEN / WHEN
        final List<String> first = page("sort=entity_name&limit=3&offset=0");

        // THEN
        assertEquals(List.of("custom.a#2", "custom.a#1", "PAR-01#2"), first);
    }

    @Test
    @DisplayName("the total and next_offset describe the whole history, not the page")
    void findAuditEvents_entityName_keepsTotalAndNextOffset() throws Exception {
        // GIVEN / WHEN
        final String firstBody = mvc.perform(admin("sort=entity_name&limit=5&offset=0")).andReturn().getResponse()
                .getContentAsString();
        final String lastBody = mvc.perform(admin("sort=entity_name&limit=5&offset=10")).andReturn().getResponse()
                .getContentAsString();

        // THEN the twelve rows of this organization, and none of the other organization
        assertEquals(12, ((Number) JsonPath.read(firstBody, "$.total")).intValue());
        assertEquals(5, ((Number) JsonPath.read(firstBody, "$.next_offset")).intValue());
        assertEquals(12, ((Number) JsonPath.read(lastBody, "$.total")).intValue());
        assertNull(JsonPath.<Object>read(lastBody, "$.next_offset"));
    }

    @Test
    @DisplayName("the free text filter and the name order work together")
    void findAuditEvents_entityNameWithText_ordersTheFilteredRows() throws Exception {
        // GIVEN / WHEN: the text matches the names Bravo global and Echo global
        final List<String> rows = page("sort=entity_name,desc&q=global&limit=10&offset=0");

        // THEN
        assertEquals(List.of("PAR-02#2", "PAR-02#1", "PAR-01#2", "PAR-01#1"), rows);
    }

    @Test
    @DisplayName("without sort the order is still the newest change first")
    void findAuditEvents_noSort_keepsNewestFirst() throws Exception {
        // GIVEN / WHEN
        final List<String> rows = page("limit=5&offset=0");

        // THEN the slots were shuffled: PAR-01 is the newest, then custom.c
        assertEquals(List.of("PAR-01#2", "PAR-01#1", "custom.c#2", "custom.c#1", "PAR-02#2"), rows);
    }

    @Test
    @DisplayName("an unknown sort field answers 400")
    void findAuditEvents_unknownSort_returnsBadRequest() throws Exception {
        // GIVEN / WHEN / THEN
        mvc.perform(admin("sort=entity_label")).andExpect(status().isBadRequest());
    }
}
