package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditQueryService;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import ar.edu.utn.frc.tup.p4.administration.testsupport.AuditGoldenDataset;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.support.ReportingPostgresTestProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in capture of the unchanged legacy audit read side on PostgreSQL. */
@SpringBootTest
@Testcontainers
@Transactional
@Tag("integration")
@Tag("golden-capture")
@DisplayName("Legacy administrative audit golden capture")
@EnabledIfSystemProperty(named = "audit.golden.capture", matches = "true")
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@RequiredArgsConstructor
class AuditGoldenCaptureTest {

    /** Source resource directory, deliberately not the target classpath copy. */
    private static final Path OUTPUT = Path.of("src/test/resources/audit/golden");
    /** Second default-size window. */
    private static final int PAGE_OFFSET = 50;
    /** Inclusive lower bound at an existing fixture history timestamp. */
    private static final int FROM_MINUTE = 20;
    /** Inclusive upper bound at an existing fixture history timestamp. */
    private static final int TO_MINUTE = 30;
    /** Real PostgreSQL with the production Flyway schema. */
    @Container
    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer("postgres:16-alpine");
    /** Actual application use case; never mocked or reconstructed. */
    private final AdministrativeAuditQueryService service;
    /** Real application JSON serialization, including wire annotations. */
    private final ObjectMapper objectMapper;
    /** Legacy history repository used by the reusable fixture. */
    private final OrganizationParameterHistoryRepository historyRepository;
    /** Legacy definition repository used by the reusable fixture. */
    private final OrganizationParameterDefinitionRepository definitionRepository;
    /** Persistence context for safe fixture ID normalization. */
    private final EntityManager entityManager;
    /** Fixture-only updates of generated IDs. */
    private final JdbcTemplate jdbc;

    /**
     * Registers the same PostgreSQL setup as the neighboring audit tests.
     * @param registry Spring dynamic properties
     */
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        ReportingPostgresTestProperties.register(registry, POSTGRES);
        registry.add("reporting.projection.enabled", () -> "false");
    }

    /** Releases the synthetic Gateway request even if capture fails. */
    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * Writes only real service responses; transaction rollback removes seeds.
     * @throws IOException if a golden cannot be written
     */
    @Test
    @DisplayName("Capture eleven legacy queries using deterministic repository data")
    void findAuditEvents_fixedLegacyDataset_writesGoldenPages() throws IOException {
        // GIVEN
        new AuditGoldenDataset(historyRepository, definitionRepository, entityManager, jdbc).seed();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER,
                AuditGoldenDataset.ORGANIZATION_ID.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        Files.createDirectories(OUTPUT);

        // WHEN
        Map<String, AuditQueryDto> queries = queries();
        for (Map.Entry<String, AuditQueryDto> entry : queries.entrySet()) {
            capture(entry.getKey(), entry.getValue());
        }

        // THEN
        AuditPageDto baseline = service.findAuditEvents(queries.get("default"));
        assertThat(baseline.getTotal()).isEqualTo(
                (long) AuditGoldenDataset.OWN_HISTORY_COUNT + AuditGoldenDataset.OWN_DEFINITION_COUNT);
        assertThat(baseline.getNextOffset()).isEqualTo(PAGE_OFFSET);
        assertThat(baseline.getItems()).hasSize(PAGE_OFFSET);
    }

    /**
     * Defines replayable service inputs, excluding actor-name order.
     * @return queries in stable file emission order
     */
    private static Map<String, AuditQueryDto> queries() {
        Map<String, AuditQueryDto> queries = new LinkedHashMap<>();
        queries.put("default", AuditQueryDto.builder().build());
        queries.put("sort-entity_key-asc", AuditQueryDto.builder().sort("entity_key,asc").build());
        queries.put("sort-entity_name-desc", AuditQueryDto.builder().sort("entity_name,desc").build());
        queries.put("sort-event_type-asc", AuditQueryDto.builder().sort("event_type,asc").build());
        queries.put("sort-entity_type-desc", AuditQueryDto.builder().sort("entity_type,desc").build());
        queries.put("filter-resource", AuditQueryDto.builder().resource("org.golden.beta").build());
        queries.put("filter-eventType", AuditQueryDto.builder()
                .eventType(List.of(AuditActions.PARAMETER_DEFINITION_CREATED)).build());
        queries.put("filter-from-to", AuditQueryDto.builder()
                .from(AuditGoldenDataset.BASE.plusMinutes(FROM_MINUTE).toInstant(ZoneOffset.UTC))
                .to(AuditGoldenDataset.BASE.plusMinutes(TO_MINUTE).toInstant(ZoneOffset.UTC)).build());
        queries.put("q-key", AuditQueryDto.builder().q("golden.gamma").build());
        queries.put("q-name", AuditQueryDto.builder().q("ALPHA golden").build());
        queries.put("paging-offset-50", AuditQueryDto.builder().offset(PAGE_OFFSET).build());
        return queries;
    }

    /** Serializes the recorded input and untouched page using the app mapper.
     * @param name resource basename
     * @param query exact service input, including unset defaults
     * @throws IOException if serialization or writing fails
     */
    private void capture(String name, AuditQueryDto query) throws IOException {
        AuditPageDto page = service.findAuditEvents(query);
        assertThat(page.getItems()).as(name).isNotEmpty();
        Map<String, Object> golden = new LinkedHashMap<>();
        golden.put("query", query);
        golden.put("page", page);
        String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(golden);
        Files.writeString(OUTPUT.resolve(name + ".json"), json + "\n", StandardCharsets.UTF_8);
    }
}
