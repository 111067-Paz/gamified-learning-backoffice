package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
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

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The order of GET /audit?sort=entity_name on the embedded database: the name of a row is the own
 * definition of the organization, else the catalogue name, else the key, compared ignoring case.
 * H2 sorts by code point (capitals before lowercase) and puts nulls first ascending, so a swapped
 * coalesce, a dropped key fallback or a case-sensitive comparison each change the order asserted here.
 */
@DataJpaTest
@Tag("unit")
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class AuditEntityNameOrderTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0, 0);

    /**
     * Keys in the order their shown name sorts ascending ignoring case: a.key (no name source, the key),
     * alpha lowercase (catalogue), Mike own (own), orphan.key (no name source), Quebec own (own, over a
     * catalogue name that would sort earlier) and Zeta Upper (own).
     */
    private static final List<String> ASCENDING = List.of(
            "A.key", "custom.alpha", "custom.mid", "orphan.key", "custom.both", "custom.zeta");

    private final GlobalParameterRepository parameterRepository;

    private final OrganizationParameterHistoryRepository historyRepository;

    private final OrganizationParameterDefinitionRepository definitionRepository;

    private AdministrativeAuditQueryServiceImpl service;

    AuditEntityNameOrderTest(final GlobalParameterRepository parameterRepository,
                             final OrganizationParameterHistoryRepository historyRepository,
                             final OrganizationParameterDefinitionRepository definitionRepository) {
        this.parameterRepository = parameterRepository;
        this.historyRepository = historyRepository;
        this.definitionRepository = definitionRepository;
    }

    @BeforeEach
    void setUp() {
        service = new AdministrativeAuditQueryServiceImpl(
                new AuditHistoryPager(historyRepository, parameterRepository, definitionRepository,
                        new AuditActorNameLookup(new NoOpExportNameResolver())), historyRepository, new AuditEntryMapper());
        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        final UUID otherOrganization = UUID.randomUUID();
        shared("custom.alpha", "alpha lowercase");
        shared("custom.both", "Bravo shared");
        define(TestOrganizations.ORGANIZATION_ID, "custom.mid", "Mike own");
        define(TestOrganizations.ORGANIZATION_ID, "custom.both", "Quebec own");
        define(TestOrganizations.ORGANIZATION_ID, "custom.zeta", "Zeta Upper");
        // Another organization names a key of this one differently: it must not move the rows.
        define(otherOrganization, "custom.mid", "Aaa other organization");
        final List<String> shuffled = List.of("custom.zeta", "A.key", "custom.both", "orphan.key", "custom.alpha",
                "custom.mid");
        for (int index = 0; index < shuffled.size(); index++) {
            record(shuffled.get(index), index);
        }
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private void shared(final String key, final String name) {
        parameterRepository.saveAndFlush(GlobalParameter.builder().paramKey(key).name(name).value(1).version(1)
                .status("CONFIRMED").valueType("INTEGER").build());
    }

    private void define(final UUID organization, final String key, final String name) {
        final OrganizationParameterDefinition definition = new OrganizationParameterDefinition();
        definition.setOrganizationId(organization);
        definition.setParamKey(key);
        definition.setName(name);
        definition.setOwnerMicroservice("backoffice-service");
        definition.setParameterType("COURSE");
        definition.setValueType("INTEGER");
        definition.setDefaultValue(1);
        definition.setStatus("ACTIVE");
        definition.setOrigin("MANUAL");
        definition.setCreatedAt(BASE);
        definition.setCreatedBy("test");
        definitionRepository.saveAndFlush(definition);
    }

    private void record(final String key, final int slot) {
        historyRepository.saveAndFlush(OrganizationParameterHistory.builder()
                .organizationId(TestOrganizations.ORGANIZATION_ID).paramKey(key).value(10).version(1)
                .reason("change").updatedBy("usr-admin").updatedAt(BASE.plusMinutes(slot)).build());
    }

    private List<String> keysSortedBy(final String sort) {
        return service.findAuditEvents(AuditQueryDto.builder().sort(sort).limit(50)
                        .eventType(List.of("PARAMETER_CHANGED")).build()).getItems().stream()
                .map(AuditEntryDto::getEntityKey).toList();
    }

    @Test
    @DisplayName("ascending uses the own name over the catalogue, the key as fallback and ignores case")
    void findAuditEvents_entityNameAsc_ownNameThenCatalogueThenKeyIgnoringCase() {
        // GIVEN six keys whose shown names differ in source and in case

        // WHEN
        final List<String> keys = keysSortedBy("entity_name,asc");

        // THEN
        assertEquals(ASCENDING, keys);
    }

    @Test
    @DisplayName("descending is the exact reverse of ascending")
    void findAuditEvents_entityNameDesc_reversesTheAscendingOrder() {
        // GIVEN the same six keys

        // WHEN
        final List<String> keys = keysSortedBy("entity_name,desc");

        // THEN
        assertEquals(ASCENDING.reversed(), keys);
    }
}
