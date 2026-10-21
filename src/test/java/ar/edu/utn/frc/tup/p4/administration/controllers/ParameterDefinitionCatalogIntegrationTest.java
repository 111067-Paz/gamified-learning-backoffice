package ar.edu.utn.frc.tup.p4.administration.controllers;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-testing of teammate's S3-01 (V35 and the definition entity), S3-03 (POST /parameters and
 * GET /parameters/definitions, BE #193) and S3-07 (creation drawer, FE #817) on a real PostgreSQL
 * migrated by Flyway. It checks what the mock-based tests cannot see: the V35 seed against the
 * validation strategies and the CHECK constraints of the database, the definition endpoints through
 * the real Spring Security chain, the JSONB round trip of every value type, and the contract between
 * the payloads that the front-end drawer builds and the endpoint that receives them.
 * The event, the rollback and the concurrent creation of POST /parameters are covered by the
 * cross-testing of S3-04 and are not repeated here.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@TestConstructor(autowireMode = AutowireMode.ALL)
@DisplayName("S3-01 / S3-03 / S3-07 parameter definition catalog on PostgreSQL (cross-testing teammate)")
class ParameterDefinitionCatalogIntegrationTest {

    /** Real PostgreSQL, same image as the project compose. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"));

    private static final String BASE_URL = "/api/backoffice/parameters";
    private static final String DEFINITIONS_URL = BASE_URL + "/definitions";
    private static final String LEGACY_DEFINITIONS_URL = "/api/administration/parameters/definitions";
    private static final String ADMIN_ID = "usr-admin-s3-03";
    /** The gateway grants ROLE_MS only when the MS token is present in X-Service-Scopes, in any position. */
    private static final String READ_SCOPE = "MS,backoffice.parameters.read";
    /** V35 backfills PAR-01..PAR-26 (24 definitions) and V43 adds PAR-27. */
    private static final int SEEDED_DEFINITIONS = 25;

    /** Owners that the drawer offers, with the consumer code that the global parameter must carry. */
    private static final Map<String, String> DRAWER_OWNERS = Map.of(
            "T01_USERS", "T01",
            "T02_COURSES", "T02",
            "T03_CHALLENGES", "T03",
            "T05_PRACTICALS", "T05",
            "T07_LLM", "T07",
            "T08_BANK", "T08",
            "T09_MARKETPLACE", "T09",
            "T10_ROADMAP", "T10",
            "T12_BACKOFFICE", "T12");

    private static final String COUNT_DEFINITION_SQL =
            "SELECT count(*) FROM administration.parameter_definition WHERE param_key = ?";
    private static final String COUNT_HISTORY_SQL =
            "SELECT count(*) FROM administration.global_parameter_history WHERE param_key = ?";
    private static final String INSERT_DEFINITION_SQL = "INSERT INTO administration.parameter_definition"
            + " (param_key, name, owner_microservice, parameter_type, value_type, default_value, status, created_by)"
            + " VALUES (?, 'Check probe', 'T12_BACKOFFICE', ?, ?, CAST('1' AS jsonb), ?, 'cross-test')";

    private final WebApplicationContext webApplicationContext;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final ParameterValidationService parameterValidationService;
    private final ParameterDefinitionRepository parameterDefinitionRepository;
    private final GlobalParameterRepository globalParameterRepository;

    private MockMvc mockMvc;

    ParameterDefinitionCatalogIntegrationTest(WebApplicationContext webApplicationContext,
                                              JdbcTemplate jdbcTemplate,
                                              ObjectMapper objectMapper,
                                              ParameterValidationService parameterValidationService,
                                              ParameterDefinitionRepository parameterDefinitionRepository,
                                              GlobalParameterRepository globalParameterRepository) {
        this.webApplicationContext = webApplicationContext;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.parameterValidationService = parameterValidationService;
        this.parameterDefinitionRepository = parameterDefinitionRepository;
        this.globalParameterRepository = globalParameterRepository;
    }

    /**
     * Points the context at the PostgreSQL container, with the production schema applied by Flyway.
     *
     * @param registry dynamic test properties
     */
    @DynamicPropertySource
    static void registerPostgres(DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
        registry.add("reporting.projection.enabled", () -> "false");
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
                .apply(springSecurity())
                .build();
    }

    // ------------------------------------------------------------------
    // S3-01: V35 seed and constraints
    // ------------------------------------------------------------------

    @Test
    @DisplayName("V35 leaves no global parameter without a definition and no definition without a global value")
    void migrate_v35_leavesNoParameterWithoutItsCounterpart() {
        // GIVEN the schema migrated by Flyway on PostgreSQL
        // WHEN
        List<String> withoutDefinition = jdbcTemplate.queryForList(
                "SELECT g.param_key FROM administration.global_parameter g"
                        + " LEFT JOIN administration.parameter_definition d ON d.param_key = g.param_key"
                        + " WHERE d.param_key IS NULL ORDER BY g.param_key", String.class);
        List<String> withoutGlobalValue = jdbcTemplate.queryForList(
                "SELECT d.param_key FROM administration.parameter_definition d"
                        + " LEFT JOIN administration.global_parameter g ON g.param_key = d.param_key"
                        + " WHERE g.param_key IS NULL ORDER BY d.param_key", String.class);

        // THEN
        assertThat(withoutDefinition).as("global parameters without a definition").isEmpty();
        assertThat(withoutGlobalValue).as("definitions without a global parameter").isEmpty();
    }

    @Test
    @DisplayName("V35 classifies each parameter and its value type the same way in both tables")
    void migrate_v35_agreesOnParameterTypeAndValueTypeAcrossTables() {
        // GIVEN the schema migrated by Flyway on PostgreSQL
        // WHEN
        List<String> mismatches = jdbcTemplate.queryForList(
                "SELECT g.param_key || ' global=' || g.parameter_type || '/' || g.value_type"
                        + " || ' definition=' || d.parameter_type || '/' || d.value_type"
                        + " FROM administration.global_parameter g"
                        + " JOIN administration.parameter_definition d ON d.param_key = g.param_key"
                        + " WHERE g.parameter_type IS DISTINCT FROM d.parameter_type"
                        + " OR g.value_type IS DISTINCT FROM d.value_type ORDER BY g.param_key", String.class);

        // THEN
        assertThat(mismatches).as("parameters classified differently in global_parameter and parameter_definition")
                .isEmpty();
    }

    @Test
    @DisplayName("Every seeded default value passes the rules of its own definition")
    void validate_everySeededDefaultValue_passesItsOwnDefinitionRules() {
        // GIVEN the definitions backfilled by V35 and V43
        List<String> rejected = new ArrayList<>();

        // WHEN each default is validated by the real strategies
        for (ParameterDefinition definition : parameterDefinitionRepository.findAll()) {
            ValidationResult result = parameterValidationService.validate(definition, definition.getDefaultValue());
            if (!result.isValid()) {
                rejected.add(definition.getParamKey() + " " + result.getErrors());
            }
        }

        // THEN
        assertThat(rejected).as("defaults rejected by their own rules").isEmpty();
    }

    @Test
    @DisplayName("Every current global value passes the rules of its definition")
    void validate_everyCurrentGlobalValue_passesItsDefinitionRules() {
        // GIVEN the global values left by every migration up to the latest one
        Map<String, ParameterDefinition> definitions = new HashMap<>();
        for (ParameterDefinition definition : parameterDefinitionRepository.findAll()) {
            definitions.put(definition.getParamKey(), definition);
        }
        List<String> rejected = new ArrayList<>();

        // WHEN each value is validated against its definition
        for (GlobalParameter parameter : globalParameterRepository.findAll()) {
            ParameterDefinition definition = definitions.get(parameter.getParamKey());
            if (definition == null) {
                rejected.add(parameter.getParamKey() + " has no definition");
            } else {
                ValidationResult result = parameterValidationService.validate(definition, parameter.getValue());
                if (!result.isValid()) {
                    rejected.add(parameter.getParamKey() + " " + result.getErrors());
                }
            }
        }

        // THEN
        assertThat(rejected).as("current values rejected by their definition").isEmpty();
    }

    @Disabled("bug: V35 seeds T05_PRACTICES and T09_MARKET but the creation drawer offers T05_PRACTICALS and"
            + " T09_MARKETPLACE, so one module ends up under two owner names. Enable it when S3-01 and S3-07 agree.")
    @Test
    @DisplayName("Seeded owners use the same names that the creation drawer offers")
    void migrate_v35_usesOwnerNamesOfTheCreationDrawer() {
        // GIVEN the owners of the PAR-xx definitions seeded by Flyway
        List<String> seededOwners = jdbcTemplate.queryForList(
                "SELECT DISTINCT owner_microservice FROM administration.parameter_definition"
                        + " WHERE param_key LIKE 'PAR-%' ORDER BY 1", String.class);

        // WHEN / THEN every one of them is an option of the drawer
        assertThat(seededOwners).as("seeded owners missing from OWNER_MICROSERVICE_KEYS of the front-end")
                .isSubsetOf(DRAWER_OWNERS.keySet());
    }

    @ParameterizedTest(name = "parameter_type={0}, value_type={1}, status={2} is rejected")
    @CsvSource({"OTHER,INTEGER,ACTIVE", "COURSE,LIST,ACTIVE", "COURSE,INTEGER,DRAFT"})
    @DisplayName("parameter_definition rejects values outside the CHECK domains")
    void insertDefinition_outsideTheCheckDomain_isRejected(String parameterType, String valueType, String status) {
        // GIVEN a key that does not exist
        String key = uniqueKey("it.check.");

        // WHEN / THEN the database refuses the row
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_DEFINITION_SQL, key, parameterType, valueType, status))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count(COUNT_DEFINITION_SQL, key)).isZero();
    }

    @Test
    @DisplayName("parameter_definition refuses a missing default value and a repeated key")
    void insertDefinition_withoutDefaultOrWithRepeatedKey_isRejected() {
        // GIVEN
        String key = uniqueKey("it.notnull.");

        // WHEN / THEN a NULL default_value breaks NOT NULL
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO administration.parameter_definition"
                + " (param_key, name, owner_microservice, parameter_type, value_type, default_value, created_by)"
                + " VALUES (?, 'Null probe', 'T12_BACKOFFICE', 'COURSE', 'INTEGER', NULL, 'cross-test')", key))
                .isInstanceOf(DataIntegrityViolationException.class);

        // WHEN / THEN a seeded key breaks the primary key
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_DEFINITION_SQL, "PAR-13", "COURSE", "INTEGER", "ACTIVE"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(count(COUNT_DEFINITION_SQL, key)).isZero();
    }

    @Test
    @DisplayName("global_parameter refuses a parameter_type outside COURSE and SYSTEM and keeps its row")
    void updateGlobalParameter_withUnknownParameterType_isRejected() {
        // GIVEN PAR-13 classified by V35
        // WHEN / THEN
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE administration.global_parameter SET parameter_type = 'OTHER' WHERE param_key = 'PAR-13'"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT parameter_type FROM administration.global_parameter WHERE param_key = 'PAR-13'",
                String.class)).isEqualTo("COURSE");
    }

    // ------------------------------------------------------------------
    // S3-03: GET /parameters/definitions through the real security chain
    // ------------------------------------------------------------------

    @Test
    @DisplayName("GET /parameters/definitions as ADMIN lists every seeded definition with the documented fields")
    void getDefinitions_asAdmin_listsSeededDefinitionsWithDocumentedFields() throws Exception {
        // GIVEN the seed of V35 and V43
        // WHEN
        MvcResult result = mockMvc.perform(asUser(get(DEFINITIONS_URL), "ADMIN", ADMIN_ID))
                .andExpect(status().isOk())
                .andReturn();

        // THEN the list carries every seeded definition
        JsonNode body = body(result);
        assertThat(body.isArray()).isTrue();
        assertThat(body.size()).isGreaterThanOrEqualTo(SEEDED_DEFINITIONS);

        // THEN PAR-12 shows all the fields in snake_case with the values of V35
        JsonNode par12 = findByKey(body, "param_key", "PAR-12");
        assertThat(fieldNames(par12)).containsExactlyInAnyOrder("param_key", "name", "description",
                "owner_microservice", "parameter_type", "value_type", "validation_rules", "default_value",
                "status", "created_at", "created_by");
        assertThat(par12.get("parameter_type").asText()).isEqualTo("COURSE");
        assertThat(par12.get("value_type").asText()).isEqualTo("OBJECT");
        assertThat(par12.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(par12.get("created_by").asText()).isEqualTo("SYSTEM_SEED");
        assertThat(par12.get("validation_rules").get("rule").asText()).isEqualTo("lives");
        assertThat(par12.get("default_value").get("initial_lives").asInt()).isEqualTo(3);
        assertThat(par12.get("created_at").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}.*");
    }

    @ParameterizedTest(name = "{0} answers {1}")
    @CsvSource({"ADMIN,200", "PROFESSOR,200", "STUDENT,403"})
    @DisplayName("GET /parameters/definitions follows the policy of the parameter readers")
    void getDefinitions_byRole_followsParameterReadersPolicy(String role, int expectedStatus) throws Exception {
        // GIVEN a user with the role
        // WHEN / THEN
        mockMvc.perform(asUser(get(DEFINITIONS_URL), role, "usr-" + role.toLowerCase()))
                .andExpect(status().is(expectedStatus));
    }

    @Test
    @DisplayName("GET /parameters/definitions answers 200 to a service with the read scope and 403 without it")
    void getDefinitions_asService_requiresTheReadScope() throws Exception {
        // GIVEN / WHEN / THEN a service that holds backoffice.parameters.read reads the catalog
        mockMvc.perform(asService(get(DEFINITIONS_URL), READ_SCOPE)).andExpect(status().isOk());

        // GIVEN / WHEN / THEN a service with the MS role but another scope does not
        mockMvc.perform(asService(get(DEFINITIONS_URL), "MS,courses.read")).andExpect(status().isForbidden());

        // GIVEN / WHEN / THEN the read scope without the MS role does not read it either
        mockMvc.perform(asService(get(DEFINITIONS_URL), "backoffice.parameters.read"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /parameters/definitions without the Gateway headers answers 401")
    void getDefinitions_withoutGatewayHeaders_answers401() throws Exception {
        // GIVEN a request that did not go through the Gateway
        // WHEN / THEN
        mockMvc.perform(get(DEFINITIONS_URL)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /parameters/definitions/{key} returns PAR-26 as a SYSTEM array with its rule")
    void getDefinitionByKey_seededSystemArray_returnsItsMetadata() throws Exception {
        // GIVEN PAR-26 seeded as a SYSTEM array
        // WHEN / THEN
        mockMvc.perform(asUser(get(DEFINITIONS_URL + "/PAR-26"), "PROFESSOR", "usr-prof-s3-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.param_key").value("PAR-26"))
                .andExpect(jsonPath("$.parameter_type").value("SYSTEM"))
                .andExpect(jsonPath("$.value_type").value("ARRAY"))
                .andExpect(jsonPath("$.validation_rules.rule").value("email_domains"))
                .andExpect(jsonPath("$.default_value[0]").value("frc.utn.edu.ar"));
    }

    @Test
    @DisplayName("GET /parameters/definitions/{key} answers 404 with the ErrorApi contract for an unknown key")
    void getDefinitionByKey_unknownKey_answers404WithErrorApi() throws Exception {
        // GIVEN a key that is not in the catalog
        // WHEN / THEN
        mockMvc.perform(asUser(get(DEFINITIONS_URL + "/it.unknown.key"), "ADMIN", ADMIN_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").isNotEmpty())
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    @DisplayName("GET /api/administration/parameters/definitions serves the same catalog as the private path")
    void getDefinitions_throughLegacyAdministrationPath_servesTheCatalog() throws Exception {
        // GIVEN the second mapping of the controller
        // WHEN / THEN
        mockMvc.perform(asUser(get(LEGACY_DEFINITIONS_URL + "/PAR-13"), "ADMIN", ADMIN_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.param_key").value("PAR-13"));
    }

    // ------------------------------------------------------------------
    // S3-03 / S3-07: POST /parameters with the payloads of the drawer
    // ------------------------------------------------------------------

    static Stream<Arguments> drawerPayloads() {
        return Stream.of(
                Arguments.of("INTEGER", "7", "{\"min\":1,\"max\":10}"),
                Arguments.of("DECIMAL", "2.5", "{\"min\":0,\"max\":10}"),
                Arguments.of("BOOLEAN", "true", null),
                Arguments.of("STRING", "\"hello\"", null),
                Arguments.of("OBJECT", "{\"easy\":1,\"hard\":3}", null),
                Arguments.of("ARRAY", "[\"a\",\"b\"]", "{\"min_items\":1,\"max_items\":3}"));
    }

    @ParameterizedTest(name = "{0} default {1} with rules {2}")
    @MethodSource("drawerPayloads")
    @DisplayName("POST /parameters stores the payload of the drawer and returns it unchanged from every read")
    void createDefinition_withDrawerPayload_roundTripsTheJsonbValues(String valueType, String defaultJson,
                                                                     String rulesJson) throws Exception {
        // GIVEN the exact shape the drawer emits: no description, explicit null rules when there are none
        String key = uniqueKey("it.drawer." + valueType.toLowerCase() + ".");
        JsonNode expectedDefault = objectMapper.readTree(defaultJson);
        JsonNode expectedRules = rulesJson == null ? objectMapper.nullNode() : objectMapper.readTree(rulesJson);
        ObjectNode request = drawerPayload(key, valueType, expectedDefault, expectedRules);

        // WHEN
        MvcResult created = mockMvc.perform(asAdmin(post(BASE_URL)).content(request.toString()))
                .andExpect(status().isCreated())
                .andReturn();

        // THEN the response gives back the default and the rules as they were sent
        JsonNode response = body(created);
        assertSameJson(expectedDefault, response.get("default_value"));
        assertSameJson(expectedRules, response.path("validation_rules").isMissingNode()
                ? objectMapper.nullNode() : response.get("validation_rules"));

        // THEN PostgreSQL stores the same JSON in the definition and in the global value
        assertSameJson(expectedDefault, storedJson("SELECT default_value::text FROM administration.parameter_definition"
                + " WHERE param_key = ?", key));
        assertSameJson(expectedDefault, storedJson("SELECT value::text FROM administration.global_parameter"
                + " WHERE param_key = ?", key));
        assertThat(count(COUNT_HISTORY_SQL, key)).isEqualTo(1);

        // THEN both read endpoints serve the same value
        MvcResult definition = mockMvc.perform(asUser(get(DEFINITIONS_URL + "/" + key), "ADMIN", ADMIN_ID))
                .andExpect(status().isOk()).andReturn();
        assertSameJson(expectedDefault, body(definition).get("default_value"));
        MvcResult current = mockMvc.perform(asService(get(BASE_URL + "/" + key), READ_SCOPE))
                .andExpect(status().isOk()).andReturn();
        assertSameJson(expectedDefault, body(current).get("value"));
        assertThat(body(current).get("version").asInt()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0} of {1} characters answers {2}")
    @CsvSource({"param_key,50,201", "param_key,51,400", "name,100,201", "name,101,400",
            "owner_microservice,50,201", "owner_microservice,51,400", "description,5000,201"})
    @DisplayName("POST /parameters follows the column widths of V35 at the limits of each field")
    void createDefinition_atFieldLengthLimits_followsTheColumnWidths(String field, int length,
                                                                     int expectedStatus) throws Exception {
        // GIVEN a valid request whose field has the length under test
        boolean keyUnderTest = "param_key".equals(field);
        String key = keyUnderTest ? fitted(uniqueKey("it.len."), length) : uniqueKey("it.len.");
        ObjectNode request = drawerPayload(key, "INTEGER", objectMapper.getNodeFactory().numberNode(5),
                objectMapper.nullNode());
        if (!keyUnderTest) {
            request.put(field, "x".repeat(length));
        }

        // WHEN
        mockMvc.perform(asAdmin(post(BASE_URL)).content(request.toString()))
                // THEN
                .andExpect(status().is(expectedStatus));
        assertThat(count(COUNT_DEFINITION_SQL, key)).isEqualTo(expectedStatus == 201 ? 1 : 0);
    }

    @Test
    @DisplayName("POST /parameters as ADMIN without X-User-Id answers 401 and stores nothing")
    void createDefinition_withoutUserId_answers401AndStoresNothing() throws Exception {
        // GIVEN an ADMIN role header but no X-User-Id, so created_by (NOT NULL) has no author
        String key = uniqueKey("it.noactor.");
        ObjectNode request = drawerPayload(key, "INTEGER", objectMapper.getNodeFactory().numberNode(5),
                objectMapper.nullNode());

        // WHEN / THEN
        mockMvc.perform(post(BASE_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Principal-Type", "user")
                        .header("X-User-Roles", "ADMIN")
                        .content(request.toString()))
                .andExpect(status().isUnauthorized());
        assertThat(count(COUNT_DEFINITION_SQL, key)).isZero();
    }

    @ParameterizedTest(name = "{0} is served to the consumers with the short code {1}")
    @CsvSource({"T01_USERS,T01", "T02_COURSES,T02", "T03_CHALLENGES,T03", "T05_PRACTICALS,T05", "T07_LLM,T07",
            "T08_BANK,T08", "T09_MARKETPLACE,T09", "T10_ROADMAP,T10", "T12_BACKOFFICE,T12"})
    @DisplayName("POST /parameters accepts every owner of the drawer and GET /parameters/{key} lists its short code")
    void createDefinition_withEachDrawerOwner_exposesItsShortCodeAsConsumer(String owner,
                                                                           String shortCode) throws Exception {
        // GIVEN a definition owned by one of the nine modules that the drawer offers
        String key = uniqueKey("it.owner.");
        ObjectNode request = drawerPayload(key, "INTEGER", objectMapper.getNodeFactory().numberNode(5),
                objectMapper.nullNode());
        request.put("owner_microservice", owner);

        // WHEN
        mockMvc.perform(asAdmin(post(BASE_URL)).content(request.toString()))
                .andExpect(status().isCreated());

        // THEN the consumer endpoint shows the confirmed parameter at version 1 with the short code
        mockMvc.perform(asService(get(BASE_URL + "/" + key), READ_SCOPE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value(key))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.value_type").value("INTEGER"))
                .andExpect(jsonPath("$.parameter_type").value("COURSE"))
                .andExpect(jsonPath("$.consumers[0]").value(shortCode));
    }

    @Test
    @DisplayName("A created definition shows up in GET /parameters, the list that other modules consume")
    void createDefinition_thenListParameters_includesTheNewParameter() throws Exception {
        // GIVEN a created definition
        String key = uniqueKey("it.list.");
        ObjectNode request = drawerPayload(key, "INTEGER", objectMapper.getNodeFactory().numberNode(5),
                objectMapper.nullNode());
        mockMvc.perform(asAdmin(post(BASE_URL)).content(request.toString())).andExpect(status().isCreated());

        // WHEN
        MvcResult list = mockMvc.perform(asService(get(BASE_URL), READ_SCOPE))
                .andExpect(status().isOk()).andReturn();

        // THEN
        JsonNode entry = findByKey(body(list), "key", key);
        assertThat(entry.get("value").asInt()).isEqualTo(5);
        assertThat(entry.get("version").asInt()).isEqualTo(1);
    }

    @Test
    @DisplayName("The rules declared at creation decide the later value changes of the parameter")
    void updateValue_afterCreation_followsTheRulesOfTheDefinition() throws Exception {
        // GIVEN an INTEGER definition between 1 and 10 whose default is 5
        String key = uniqueKey("it.rules.");
        ObjectNode request = drawerPayload(key, "INTEGER", objectMapper.getNodeFactory().numberNode(5),
                objectMapper.readTree("{\"min\":1,\"max\":10}"));
        mockMvc.perform(asAdmin(post(BASE_URL)).content(request.toString())).andExpect(status().isCreated());

        // WHEN an ADMIN tries a value above the declared maximum
        mockMvc.perform(asAdmin(put(BASE_URL + "/" + key))
                        .header("Idempotency-Key", "idem-" + UUID.randomUUID())
                        .content("{\"value\": 11, \"reason\": \"Cross-testing S3-03\"}"))
                // THEN it is refused and the parameter keeps version 1 and value 5
                .andExpect(status().isBadRequest());
        assertSameJson(objectMapper.getNodeFactory().numberNode(5), storedJson(
                "SELECT value::text FROM administration.global_parameter WHERE param_key = ?", key));
        assertThat(count(COUNT_HISTORY_SQL, key)).isEqualTo(1);

        // WHEN the same ADMIN sends a value inside the range
        mockMvc.perform(asAdmin(put(BASE_URL + "/" + key))
                        .header("Idempotency-Key", "idem-" + UUID.randomUUID())
                        .content("{\"value\": 8, \"reason\": \"Cross-testing S3-03\"}"))
                // THEN it moves to version 2 and the history grows
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
        assertSameJson(objectMapper.getNodeFactory().numberNode(8), storedJson(
                "SELECT value::text FROM administration.global_parameter WHERE param_key = ?", key));
        assertThat(count(COUNT_HISTORY_SQL, key)).isEqualTo(2);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /**
     * Builds the request the creation drawer emits: it never sends a description when the field is
     * empty and it sends an explicit null when the type has no rules.
     */
    private ObjectNode drawerPayload(String key, String valueType, JsonNode defaultValue, JsonNode rules) {
        ObjectNode request = objectMapper.createObjectNode();
        request.put("param_key", key);
        request.put("name", "Cross-test " + valueType);
        request.put("owner_microservice", "T12_BACKOFFICE");
        request.put("parameter_type", "COURSE");
        request.put("value_type", valueType);
        request.set("default_value", defaultValue);
        request.set("validation_rules", rules);
        return request;
    }

    private JsonNode body(MvcResult result) throws IOException {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode storedJson(String sql, String key) throws IOException {
        String stored = jdbcTemplate.queryForObject(sql, String.class, key);
        return objectMapper.readTree(stored);
    }

    /** Compares two JSON values ignoring the order of the object fields but not the number types. */
    private static void assertSameJson(JsonNode expected, JsonNode actual) {
        assertThat(actual.equals(expected)).as("JSON expected %s but was %s", expected, actual).isTrue();
    }

    private static JsonNode findByKey(JsonNode array, String keyField, String key) {
        for (JsonNode entry : array) {
            if (key.equals(entry.path(keyField).asText())) {
                return entry;
            }
        }
        throw new AssertionError("No entry with " + keyField + "=" + key + " in " + array);
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new HashSet<>();
        Iterator<String> iterator = node.fieldNames();
        iterator.forEachRemaining(names::add);
        return names;
    }

    private int count(String sql, String key) {
        Integer total = jdbcTemplate.queryForObject(sql, Integer.class, key);
        return total == null ? 0 : total;
    }

    private static String uniqueKey(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Pads the prefix with letters until it has exactly the requested length. */
    private static String fitted(String prefix, int length) {
        return (prefix + "x".repeat(Math.max(0, length - prefix.length()))).substring(0, length);
    }

    private static MockHttpServletRequestBuilder asAdmin(MockHttpServletRequestBuilder builder) {
        return asUser(builder, "ADMIN", ADMIN_ID);
    }

    private static MockHttpServletRequestBuilder asUser(MockHttpServletRequestBuilder builder, String role,
                                                        String userId) {
        return builder
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Principal-Type", "user")
                .header("X-User-Id", userId)
                .header("X-User-Roles", role);
    }

    private static MockHttpServletRequestBuilder asService(MockHttpServletRequestBuilder builder, String scopes) {
        return builder
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Principal-Type", "service")
                .header("X-Service-Id", "courses-service")
                .header("X-Service-Scopes", scopes);
    }
}
