package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import ar.edu.utn.frc.tup.p4.reporting.services.impl.NoOpExportNameResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.TestConstructor;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * Runs the administrative audit service against a real JPA repository (FX-03):
 * the specifications, the newest-first order and the offset/limit window.
 */
@DataJpaTest
@Tag("unit")
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class AdministrativeAuditQueryServiceIntegrationTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0, 0);

    private final GlobalParameterRepository parameterRepository;

    private final OrganizationParameterHistoryRepository organizationRepository;

    private final OrganizationParameterDefinitionRepository organizationDefinitionRepository;

    private AdministrativeAuditQueryServiceImpl service;

    AdministrativeAuditQueryServiceIntegrationTest(GlobalParameterRepository parameterRepository,
                                                   OrganizationParameterHistoryRepository organizationRepository,
                                                   OrganizationParameterDefinitionRepository organizationDefinitionRepository) {
        this.organizationRepository = organizationRepository;
        this.organizationDefinitionRepository = organizationDefinitionRepository;
        this.parameterRepository = parameterRepository;
    }

    @BeforeEach
    void setUp() {
        service = new AdministrativeAuditQueryServiceImpl(
                new AuditHistoryPager(organizationRepository, parameterRepository, organizationDefinitionRepository,
                        new AuditActorNameLookup(new NoOpExportNameResolver())), organizationRepository, new AuditEntryMapper());
        actAsOrganization(TestOrganizations.ORGANIZATION_ID);
        // Only PAR-13 has a current parameter: PAR-01 must fall back to its key.
        parameterRepository.saveAndFlush(GlobalParameter.builder()
                .paramKey("PAR-13")
                .name("Tiempo maximo por desafio")
                .value(3)
                .version(3)
                .status("CONFIRMED")
                .valueType("INTEGER")
                .build());
        save("PAR-01", 1, "SYSTEM_SEED", BASE);
        save("PAR-13", 1, "SYSTEM_SEED", BASE.plusMinutes(1));
        save("PAR-13", 2, "usr-admin-1", BASE.plusDays(1));
        save("PAR-13", 3, "usr-admin-2", BASE.plusDays(2));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void actAsOrganization(UUID organizationId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, organizationId.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private void saveOrganizational(UUID organizationId, String key, int version, LocalDateTime at) {
        organizationRepository.saveAndFlush(OrganizationParameterHistory.builder()
                .organizationId(organizationId)
                .paramKey(key)
                .value(version * 10)
                .version(version)
                .reason("org change " + version)
                .updatedBy("usr-org-admin")
                .updatedAt(at)
                .build());
    }

    @Test
    @DisplayName("A change recorded for organization A is audited by A and by no other organization")
    void findAuditEvents_organizationalChange_isVisibleOnlyToItsOrganization() {
        // GIVEN
        UUID organizationA = UUID.randomUUID();
        UUID organizationB = UUID.randomUUID();
        saveOrganizational(organizationA, "PAR-13", 4, BASE.plusDays(3));
        saveOrganizational(organizationA, "PAR-13", 5, BASE.plusDays(4));

        // WHEN
        actAsOrganization(organizationA);
        AuditPageDto pageOfA = service.findAuditEvents(AuditQueryDto.builder().build());
        actAsOrganization(organizationB);
        AuditPageDto pageOfB = service.findAuditEvents(AuditQueryDto.builder().build());
        actAsOrganization(TestOrganizations.ORGANIZATION_ID);
        AuditPageDto pageOfOwn = service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN: A sees its two changes (with the previous value of its own scope) and nothing of another organization
        assertThat(resourcesAndVersions(pageOfA)).containsExactly("PAR-13#5", "PAR-13#4");
        assertThat(pageOfA.getItems().get(0).getOldValue()).isEqualTo(40);
        assertThat(pageOfA.getItems().get(0).getNewValue()).isEqualTo(50);
        assertThat(pageOfA.getItems().get(1).getOldValue()).isNull();
        assertThat(pageOfB.getItems()).isEmpty();
        assertThat(pageOfB.getTotal()).isZero();
        // The test organization sees its own history and none of A's changes
        assertThat(resourcesAndVersions(pageOfOwn)).containsExactly("PAR-13#3", "PAR-13#2", "PAR-13#1", "PAR-01#1");
    }

    private void save(String key, int version, String author, LocalDateTime at) {
        organizationRepository.saveAndFlush(OrganizationParameterHistory.builder()
                .organizationId(TestOrganizations.ORGANIZATION_ID)
                .paramKey(key)
                .value(version)
                .version(version)
                .reason("change " + version)
                .updatedBy(author)
                .updatedAt(at)
                .build());
    }

    private static List<String> resourcesAndVersions(AuditPageDto page) {
        return page.getItems().stream()
                .map(AuditEntryDto::getPayload)
                .map(payload -> payload.get("resource") + "#" + payload.get("version"))
                .toList();
    }

    @Test
    @DisplayName("Without filters every change is returned, newest first")
    void findAuditEvents_withoutFilters_returnsAllNewestFirst() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#3", "PAR-13#2", "PAR-13#1", "PAR-01#1");
        assertThat(page.getTotal()).isEqualTo(4L);
        assertThat(page.getNextOffset()).isNull();
    }

    @Test
    @DisplayName("The free text finds a change by part of its parameter name, ignoring case")
    void findAuditEvents_textInTheParameterName_findsItsChanges() {
        // GIVEN: only PAR-13 has a name, "Tiempo maximo por desafio"
        AuditQueryDto query = AuditQueryDto.builder().q("MAXIMO por").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#3", "PAR-13#2", "PAR-13#1");
        assertThat(page.getTotal()).isEqualTo(3L);
    }

    @Test
    @DisplayName("The free text finds a change by part of its key or of its author")
    void findAuditEvents_textInTheKeyOrTheAuthor_findsTheRows() {
        // GIVEN / WHEN
        AuditPageDto byKey = service.findAuditEvents(AuditQueryDto.builder().q("par-01").build());
        AuditPageDto byAuthor = service.findAuditEvents(AuditQueryDto.builder().q("admin-2").build());

        // THEN
        assertThat(resourcesAndVersions(byKey)).containsExactly("PAR-01#1");
        assertThat(resourcesAndVersions(byAuthor)).containsExactly("PAR-13#3");
    }

    @Test
    @DisplayName("A percent or an underscore typed in the text finds itself, not every row")
    void findAuditEvents_textWithWildcards_matchesThemLiterally() {
        // GIVEN / WHEN
        AuditPageDto percent = service.findAuditEvents(AuditQueryDto.builder().q("%").build());
        AuditPageDto underscore = service.findAuditEvents(AuditQueryDto.builder().q("_").build());

        // THEN: no row has a percent; only the two seeded by SYSTEM_SEED have a literal underscore
        assertThat(percent.getItems()).isEmpty();
        assertThat(resourcesAndVersions(underscore)).containsExactly("PAR-13#1", "PAR-01#1");
    }

    @Test
    @DisplayName("The free text narrows the total and combines with the other filters")
    void findAuditEvents_textAndActor_areCombinedWithAnd() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().q("par-13").actorId("usr-admin-1").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2");
        assertThat(page.getTotal()).isEqualTo(1L);
    }

    @Test
    @DisplayName("Sorting by key orders the whole history, not only the page, and keeps the newest first within a key")
    void findAuditEvents_sortByKey_ordersTheWholeHistory() {
        // GIVEN
        AuditQueryDto ascending = AuditQueryDto.builder().sort("entity_key,asc").build();
        AuditQueryDto descending = AuditQueryDto.builder().sort("entity_key,desc").limit(2).build();

        // WHEN
        AuditPageDto asc = service.findAuditEvents(ascending);
        AuditPageDto desc = service.findAuditEvents(descending);

        // THEN
        assertThat(resourcesAndVersions(asc)).containsExactly("PAR-01#1", "PAR-13#3", "PAR-13#2", "PAR-13#1");
        assertThat(resourcesAndVersions(desc)).containsExactly("PAR-13#3", "PAR-13#2");
        assertThat(desc.getTotal()).isEqualTo(4L);
        assertThat(desc.getNextOffset()).isEqualTo(2);
    }

    @Test
    @DisplayName("Sorting by date ascending returns the oldest change first")
    void findAuditEvents_sortByDateAscending_returnsTheOldestFirst() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().sort("occurred_at").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-01#1", "PAR-13#1", "PAR-13#2", "PAR-13#3");
    }

    @Test
    @DisplayName("Each entry carries the value before and after its change and the parameter name")
    void findAuditEvents_withoutFilters_returnsBeforeAndAfterValues() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEntityType, AuditEntryDto::getEntityKey,
                        AuditEntryDto::getSummaryLabel, AuditEntryDto::getOldValue, AuditEntryDto::getNewValue)
                .containsExactly(
                        tuple("GLOBAL_PARAMETER", "PAR-13", "Tiempo maximo por desafio", 2, 3),
                        tuple("GLOBAL_PARAMETER", "PAR-13", "Tiempo maximo por desafio", 1, 2),
                        tuple("GLOBAL_PARAMETER", "PAR-13", "Tiempo maximo por desafio", null, 1),
                        tuple("GLOBAL_PARAMETER", "PAR-01", "PAR-01", null, 1));
    }

    @Test
    @DisplayName("A filtered page still finds the value before its change outside the page")
    void findAuditEvents_actorFilter_findsPreviousVersionOutsideThePage() {
        // GIVEN: only version 3 matches, version 2 is not in the page
        AuditQueryDto query = AuditQueryDto.builder().actorId("usr-admin-2").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).singleElement()
                .satisfies(entry -> {
                    assertThat(entry.getOldValue()).isEqualTo(2);
                    assertThat(entry.getNewValue()).isEqualTo(3);
                });
    }

    @Test
    @DisplayName("A gap in the versions still finds the last value that was in force")
    void findAuditEvents_versionGap_findsTheHighestEarlierVersion() {
        // GIVEN: PAR-13 jumps from version 3 to 5
        save("PAR-13", 5, "usr-admin-3", BASE.plusDays(3));
        AuditQueryDto query = AuditQueryDto.builder().resource("PAR-13").limit(2).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getOldValue, AuditEntryDto::getNewValue)
                .containsExactly(tuple(3, 5), tuple(2, 3));
    }

    @Test
    @DisplayName("Resource and actor filters combine with AND")
    void findAuditEvents_resourceAndActor_returnsOnlyMatchingRows() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().resource(" PAR-13 ").actorId("usr-admin-1").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2");
        assertThat(page.getTotal()).isEqualTo(1L);
    }

    @Test
    @DisplayName("The time range includes both ends")
    void findAuditEvents_timeRange_includesBothEnds() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder()
                .from(Instant.parse("2026-10-01T12:01:00Z"))
                .to(Instant.parse("2026-10-02T12:00:00Z"))
                .build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2", "PAR-13#1");
    }

    @Test
    @DisplayName("Offset and limit read a window that does not start at a page boundary")
    void findAuditEvents_offsetAndLimit_readsTheWindow() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().offset(1).limit(2).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(resourcesAndVersions(page)).containsExactly("PAR-13#2", "PAR-13#1");
        assertThat(page.getTotal()).isEqualTo(4L);
        assertThat(page.getNextOffset()).isEqualTo(3);
    }

    @Test
    @DisplayName("Only organization-owned definition creations enter the page and all filters apply")
    void findAuditEvents_organizationDefinitions_filtersAndIsolatesCreations() {
        // GIVEN
        saveDefinition(TestOrganizations.ORGANIZATION_ID, "org.limit", "Own %_limit", "creator", BASE);
        saveDefinition(UUID.randomUUID(), "org.limit", "Other limit", "creator", BASE);
        saveDefinition(TestOrganizations.ORGANIZATION_ID, "org.other", "Other own", "another", BASE.plusDays(1));
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("PARAMETER_DEFINITION_CREATED"))
                .resource("org.limit").actorId("creator").q("%_LIMIT")
                .from(Instant.parse("2026-10-01T12:00:00Z")).to(Instant.parse("2026-10-01T12:00:00Z")).build();
        // WHEN
        AuditPageDto page = service.findAuditEvents(query);
        // THEN
        assertThat(page.getTotal()).isEqualTo(1L);
        assertThat(page.getItems()).singleElement().satisfies(entry -> {
            assertThat(entry.getEventType()).isEqualTo("PARAMETER_DEFINITION_CREATED");
            assertThat(entry.getEntityType()).isEqualTo("PARAMETER_DEFINITION");
            assertThat(entry.getSummaryLabel()).isEqualTo("Own %_limit");
        });
        assertThat(service.findAuditEvents(AuditQueryDto.builder().eventType(query.getEventType())
                .q("absent").build()).getTotal()).isZero();
        assertThat(service.findAuditEvents(AuditQueryDto.builder().eventType(query.getEventType())
                .actorId("absent").build()).getTotal()).isZero();
        assertThat(service.findAuditEvents(AuditQueryDto.builder().eventType(query.getEventType())
                .resource("absent").build()).getTotal()).isZero();
        assertThat(service.findAuditEvents(AuditQueryDto.builder().eventType(query.getEventType())
                .from(Instant.parse("2027-01-01T00:00:00Z")).build()).getTotal()).isZero();
        assertThat(service.findAuditEvents(AuditQueryDto.builder().eventType(query.getEventType())
                .to(Instant.parse("2026-01-01T00:00:00Z")).build()).getTotal()).isZero();
    }

    private void saveDefinition(UUID organizationId, String key, String name, String actor, LocalDateTime at) {
        OrganizationParameterDefinition definition = new OrganizationParameterDefinition();
        definition.setOrganizationId(organizationId);
        definition.setParamKey(key);
        definition.setName(name);
        definition.setOwnerMicroservice("backoffice-service");
        definition.setParameterType("COURSE");
        definition.setValueType("INTEGER");
        definition.setDefaultValue(1);
        definition.setStatus("ACTIVE");
        definition.setOrigin("MANUAL");
        definition.setCreatedAt(at);
        definition.setCreatedBy(actor);
        organizationDefinitionRepository.saveAndFlush(definition);
    }


}
