package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit tests of filtering, merging and paging both organization-owned audit sources. */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
class AdministrativeAuditQueryServiceImplTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0);
    private static final UUID ID = UUID.fromString("7f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10");

    @Mock
    private OrganizationParameterHistoryRepository organizationHistoryRepository;
    @Mock
    private GlobalParameterRepository parameterRepository;
    @Mock
    private OrganizationParameterDefinitionRepository organizationDefinitionRepository;
    @Mock
    private AuditEntryMapper auditEntryMapper;
    @Mock
    private AuditActorNameLookup actorNameLookup;
    @InjectMocks
    private AdministrativeAuditQueryServiceImpl service;

    @BeforeEach
    void setOrganization() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, TestOrganizations.ORGANIZATION_ID.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("Unknown event types return an empty page without reading either source")
    void findAuditEvents_otherTypes_skipsBothSources() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("MODEL_CHANGED")).build();
        // WHEN
        AuditPageDto page = service.findAuditEvents(query);
        // THEN
        assertThat(page.getItems()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.getNextOffset()).isNull();
        verifyNoInteractions(organizationHistoryRepository, organizationDefinitionRepository, parameterRepository);
    }

    @Test
    @DisplayName("An empty filtered history skips predecessor and metadata queries")
    void findAuditEvents_emptySources_returnsEmptyPage() {
        // GIVEN / WHEN
        AuditPageDto page = service.findAuditEvents(null);
        // THEN
        assertThat(page.getItems()).isEmpty();
        assertThat(page.getTotal()).isZero();
        verifyNoInteractions(parameterRepository, auditEntryMapper);
        assertThat(page.isSortApplied()).isTrue();
        verifyNoInteractions(actorNameLookup);
    }

    @ParameterizedTest
    @CsvSource({"event_type,asc,CHANGE,CREATION", "event_type,desc,CREATION,CHANGE",
            "entity_type,asc,CHANGE,CREATION", "entity_type,desc,CREATION,CHANGE"})
    @DisplayName("Source constants are ordered across the complete merge before pagination")
    void findAuditEvents_sourceSort_pagesTheMergedOrder(String field, String direction, String first, String second) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        givenSources(List.of(change), List.of(creation));
        when(auditEntryMapper.toEntry(any(), any(), any())).thenReturn(entry("CHANGE"));
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(creation)).thenReturn(entry("CREATION"));
        // WHEN
        AuditPageDto pageOne = service.findAuditEvents(AuditQueryDto.builder()
                .sort(field + "," + direction).limit(1).build());
        AuditPageDto pageTwo = service.findAuditEvents(AuditQueryDto.builder()
                .sort(field + "," + direction).limit(1).offset(1).build());
        // THEN
        assertThat(pageOne.getItems()).extracting(AuditEntryDto::getEventId).containsExactly(first);
        assertThat(pageTwo.getItems()).extracting(AuditEntryDto::getEventId).containsExactly(second);
        assertThat(pageOne.getTotal()).isEqualTo(2L);
        assertThat(pageOne.getNextOffset()).isEqualTo(1);
        assertThat(pageTwo.getNextOffset()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"occurred_at,asc,CREATION,CHANGE", "occurred_at,desc,CHANGE,CREATION",
            "entity_key,asc,CHANGE,CREATION", "entity_key,desc,CREATION,CHANGE",
            "entity_name,asc,CREATION,CHANGE", "entity_name,desc,CHANGE,CREATION"})
    @DisplayName("Existing sort fields order both sources before slicing")
    void findAuditEvents_existingSorts_preservesOrdering(String field, String direction, String first, String second) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterDefinition creation = definition("org.limit", "alpha", BASE);
        givenSources(List.of(change), List.of(creation));
        when(parameterRepository.findByParamKeyIn(any())).thenReturn(List.of(
                GlobalParameter.builder().paramKey("PAR-01").name("Zeta").build()));
        when(auditEntryMapper.toEntry(any(), any(), any())).thenReturn(entry("CHANGE"));
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(creation)).thenReturn(entry("CREATION"));
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().sort(field + "," + direction).build());
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly(first, second);
    }

    @Test
    @DisplayName("A history row retains its immediately previous value and organization-owned name")
    void findAuditEvents_historyRow_usesTenantPredecessorAndName() {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE);
        OrganizationParameterHistory previous = history("PAR-01", 2, BASE.minusDays(1));
        givenSources(List.of(change), List.of());
        when(organizationHistoryRepository.findPreviousVersionsOf(TestOrganizations.ORGANIZATION_ID, List.of(ID)))
                .thenReturn(List.of(previous));
        when(parameterRepository.findByParamKeyIn(any())).thenReturn(List.of(
                GlobalParameter.builder().paramKey("PAR-01").name("Shared").build()));
        when(organizationDefinitionRepository.findAllByOrganizationIdAndParamKeyIn(
                TestOrganizations.ORGANIZATION_ID, List.of("PAR-01")))
                .thenReturn(List.of(definition("PAR-01", "Own name", BASE.minusDays(2))));
        when(auditEntryMapper.toEntry(any(), any(), eq("Own name"))).thenReturn(entry("CHANGE"));
        // WHEN
        AuditPageDto page = service.findAuditEvents(null);
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("CHANGE");
        verify(auditEntryMapper).toEntry(any(GlobalParameterHistory.class),
                argThat(row -> row.getVersion() == 2), eq("Own name"));
    }

    @Test
    @DisplayName("A creation-only filter never queries organization history")
    void findAuditEvents_creationFilter_readsOnlyDefinitions() {
        // GIVEN
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        when(organizationDefinitionRepository.findAll(any(Specification.class))).thenReturn(List.of(creation));
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(creation)).thenReturn(entry("CREATION"));
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder()
                .eventType(List.of("PARAMETER_DEFINITION_CREATED")).build());
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("CREATION");
        verifyNoInteractions(organizationHistoryRepository);
    }

    @Test
    @DisplayName("A changes-only filter never selects creation rows")
    void findAuditEvents_changeFilter_readsOnlyHistory() {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE);
        when(organizationHistoryRepository.findAll(any(Specification.class))).thenReturn(List.of(change));
        when(auditEntryMapper.toEntry(any(), isNull(), isNull())).thenReturn(entry("CHANGE"));
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder()
                .eventType(List.of("PARAMETER_CHANGED")).build());
        // THEN
        assertThat(page.getItems()).hasSize(1);
        verify(organizationHistoryRepository).findPreviousVersionsOf(TestOrganizations.ORGANIZATION_ID, List.of(ID));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null,null,1", "0,-1,1", "1,1,0", "250,0,1"})
    @DisplayName("Limits and offsets are normalized before slicing")
    void findAuditEvents_invalidWindow_normalizesBounds(Integer limit, Integer offset, int size) {
        // GIVEN
        givenSources(List.of(history("PAR-01", 1, BASE)), List.of());
        if (size > 0) {
            when(auditEntryMapper.toEntry(any(), any(), any())).thenReturn(entry("CHANGE"));
        }
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().limit(limit).offset(offset).build());
        // THEN
        assertThat(page.getItems()).hasSize(size);
        assertThat(page.getTotal()).isEqualTo(1L);
    }

    private void givenSources(List<OrganizationParameterHistory> history,
                              List<OrganizationParameterDefinition> definitions) {
        when(organizationHistoryRepository.findAll(any(Specification.class))).thenReturn(history);
        when(organizationDefinitionRepository.findAll(any(Specification.class))).thenReturn(definitions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"asc", "desc"})
    @DisplayName("Actor names sort both sources before paging and keep unknown actors last")
    void findAuditEvents_actorNameSort_mergesNamesBeforePaging(String direction) {
        // GIVEN
        OrganizationParameterHistory zeta = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterHistory unknown = history("PAR-02", 1, BASE.plusDays(2));
        unknown.setId(UUID.randomUUID());
        unknown.setUpdatedBy(null);
        OrganizationParameterDefinition alpha = definition("org.limit", "Limit", BASE);
        givenSources(List.of(unknown, zeta), List.of(alpha));
        when(actorNameLookup.namesOf(any(), eq(TestOrganizations.ORGANIZATION_ID)))
                .thenReturn(Map.of("usr-admin", "Zeta Person", "usr-creator", "alpha Person"));
        when(auditEntryMapper.toEntry(any(), any(), any())).thenAnswer(invocation -> {
            GlobalParameterHistory row = invocation.getArgument(0);
            return entry(row.getParamKey());
        });
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(alpha)).thenReturn(entry("org.limit"));
        // WHEN
        AuditPageDto first = service.findAuditEvents(AuditQueryDto.builder()
                .sort("ACTOR_NAME," + direction).limit(1).build());
        AuditPageDto rest = service.findAuditEvents(AuditQueryDto.builder()
                .sort("actor_name," + direction).limit(2).offset(1).build());
        // THEN
        assertThat(first.isSortApplied()).isTrue();
        assertThat(first.getItems()).extracting(AuditEntryDto::getEventId)
                .containsExactly("asc".equals(direction) ? "org.limit" : "PAR-01");
        assertThat(rest.getItems()).extracting(AuditEntryDto::getEventId)
                .containsExactly("asc".equals(direction) ? "PAR-01" : "org.limit", "PAR-02");
        assertThat(first.getTotal()).isEqualTo(3L);
        assertThat(first.getNextOffset()).isEqualTo(1);
        assertThat(rest.getNextOffset()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"2000,true", "2001,false"})
    @DisplayName("The cap counts filtered changes and creations together, with 2000 still eligible")
    void findAuditEvents_nameSortCap_boundsLookup(int count, boolean applied) {
        // GIVEN
        List<OrganizationParameterHistory> rows = IntStream.range(0, count - 1).mapToObj(index -> {
            OrganizationParameterHistory row = history("PAR-01", index + 1, BASE.plusSeconds(index));
            row.setId(new UUID(0L, index + 1L));
            return row;
        }).toList();
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE.minusDays(1));
        givenSources(rows, List.of(creation));
        if (applied) {
            when(actorNameLookup.namesOf(any(), eq(TestOrganizations.ORGANIZATION_ID)))
                    .thenReturn(Map.of("usr-admin", "Zeta", "usr-creator", "Alpha"));
            when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(creation)).thenReturn(entry("CREATION"));
        } else {
            when(auditEntryMapper.toEntry(any(), any(), any())).thenReturn(entry("NEWEST"));
        }
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().sort("actor_name").limit(1).build());
        // THEN
        assertThat(page.getTotal()).isEqualTo((long) count);
        assertThat(page.isSortApplied()).isEqualTo(applied);
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId)
                .containsExactly(applied ? "CREATION" : "NEWEST");
        if (!applied) {
            verifyNoInteractions(actorNameLookup);
            verify(auditEntryMapper).toEntry(argThat(row -> row.getVersion() == count - 1), any(), any());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("Disabled or unavailable names fall back to newest first and signal sort_applied false")
    void findAuditEvents_noNames_fallsBackWithoutClaimingNameSort(boolean emptyNames) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        givenSources(List.of(change), List.of(creation));
        when(actorNameLookup.namesOf(any(), eq(TestOrganizations.ORGANIZATION_ID)))
                .thenReturn(emptyNames ? Map.of() : Map.of("usr-admin", " "));
        when(auditEntryMapper.toEntry(any(), any(), any())).thenReturn(entry("CHANGE"));
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(creation)).thenReturn(entry("CREATION"));
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().sort("actor_name,desc").build());
        // THEN
        assertThat(page.isSortApplied()).isFalse();
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("CHANGE", "CREATION");
    }

    @ParameterizedTest
    @ValueSource(strings = {"asc", "desc"})
    @DisplayName("Equal actor names ignore case and retain newest/time/version/unsigned UUID tie-breaks")
    void findAuditEvents_equalNames_retainsStableTieBreaks(String direction) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 1, BASE);
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        givenSources(List.of(change), List.of(creation));
        when(actorNameLookup.namesOf(any(), eq(TestOrganizations.ORGANIZATION_ID)))
                .thenReturn(Map.of("usr-admin", " Person ", "usr-creator", "person"));
        when(auditEntryMapper.toEntry(any(), any(), any())).thenReturn(entry("CHANGE"));
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(creation)).thenReturn(entry("CREATION"));
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().sort("actor_name," + direction).build());
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("CREATION", "CHANGE");
    }

    private static OrganizationParameterHistory history(String key, int version, LocalDateTime at) {
        return OrganizationParameterHistory.builder().id(ID).organizationId(TestOrganizations.ORGANIZATION_ID)
                .paramKey(key).value(version).version(version).updatedAt(at).updatedBy("usr-admin").build();
    }

    private static OrganizationParameterDefinition definition(String key, String name, LocalDateTime at) {
        OrganizationParameterDefinition definition = new OrganizationParameterDefinition();
        definition.setId(UUID.fromString("8f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10"));
        definition.setOrganizationId(TestOrganizations.ORGANIZATION_ID);
        definition.setParamKey(key);
        definition.setName(name);
        definition.setCreatedBy("usr-creator");
        definition.setCreatedAt(at);
        return definition;
    }

    private static AuditEntryDto entry(String id) {
        return AuditEntryDto.builder().eventId(id).build();
    }
}
