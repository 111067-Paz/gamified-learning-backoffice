package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the administrative audit read from the parameter history (FX-03).
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
class AdministrativeAuditQueryServiceImplTest {

    private static final UUID ROW_ID = UUID.fromString("7f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10");

    @Mock
    private GlobalParameterHistoryRepository historyRepository;

    @Mock
    private OrganizationParameterHistoryRepository organizationHistoryRepository;

    @Mock
    private GlobalParameterRepository parameterRepository;

    @Mock
    private ParameterDefinitionRepository definitionRepository;

    @Spy
    private AuditEntryMapper auditEntryMapper = new AuditEntryMapper();

    @InjectMocks
    private AdministrativeAuditQueryServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void actAsTheFirstOrganization() {
        actAsOrganization(OrganizationContext.TUP_ORGANIZATION_ID);
        lenient().when(organizationHistoryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));
    }

    private static void actAsOrganization(UUID organizationId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, organizationId.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static OrganizationParameterHistory organizationRow(UUID organizationId, String key, int version,
                                                                Object value, LocalDateTime at) {
        return OrganizationParameterHistory.builder()
                .id(UUID.randomUUID())
                .organizationId(organizationId)
                .paramKey(key)
                .value(value)
                .version(version)
                .reason("org change")
                .updatedBy("usr-org-admin")
                .updatedAt(at)
                .build();
    }

    @Test
    @DisplayName("Another organization reads its own history and never the shared legacy history of TUP")
    @SuppressWarnings("unchecked")
    void findAuditEvents_otherOrganization_readsOnlyItsOwnHistory() {
        // GIVEN
        UUID organizationB = UUID.randomUUID();
        actAsOrganization(organizationB);
        OrganizationParameterHistory change = organizationRow(organizationB, "PAR-13", 4, 9,
                LocalDateTime.of(2026, 10, 7, 10, 0, 0));
        OrganizationParameterHistory before = organizationRow(organizationB, "PAR-13", 3, 6,
                LocalDateTime.of(2026, 10, 6, 10, 0, 0));
        when(organizationHistoryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(change)));
        when(organizationHistoryRepository.findPreviousVersionsOf(eq(organizationB), any()))
                .thenReturn(List.of(before));

        // WHEN
        AuditPageDto page = service.findAuditEvents(null);

        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEntityKey, AuditEntryDto::getOldValue,
                AuditEntryDto::getNewValue).containsExactly(tuple("PAR-13", 6, 9));
        verifyNoInteractions(historyRepository);
    }

    @Test
    @DisplayName("TUP sees its own changes merged, newest first, with the legacy shared history")
    void findAuditEvents_firstOrganization_mergesOwnAndLegacyHistory() {
        // GIVEN
        OrganizationParameterHistory recent = organizationRow(OrganizationContext.TUP_ORGANIZATION_ID, "PAR-13",
                4, 9, LocalDateTime.of(2026, 10, 7, 10, 0, 0));
        when(organizationHistoryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(recent)));
        givenHistory(List.of(row()), 1);

        // WHEN
        AuditPageDto page = service.findAuditEvents(null);

        // THEN
        assertThat(page.getTotal()).isEqualTo(2L);
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId)
                .containsExactly(recent.getId().toString(), ROW_ID.toString());
    }

    private static GlobalParameterHistory row() {
        return GlobalParameterHistory.builder()
                .id(ROW_ID)
                .paramKey("PAR-13")
                .value(Map.of("max", 5))
                .version(3)
                .reason("Meeting adjustment")
                .updatedBy("usr-admin-1")
                .updatedAt(LocalDateTime.of(2026, 10, 6, 15, 30, 0))
                .build();
    }

    private static GlobalParameterHistory version(String key, int version, Object value, LocalDateTime updatedAt) {
        return GlobalParameterHistory.builder()
                .id(UUID.randomUUID())
                .paramKey(key)
                .value(value)
                .version(version)
                .reason("change " + version)
                .updatedBy("usr-admin-1")
                .updatedAt(updatedAt)
                .build();
    }

    private static GlobalParameterHistory version(String key, int version, Object value) {
        return GlobalParameterHistory.builder()
                .id(UUID.randomUUID())
                .paramKey(key)
                .value(value)
                .version(version)
                .reason("change " + version)
                .updatedBy("usr-admin-1")
                .updatedAt(LocalDateTime.of(2026, 10, 6, 15, 30, 0))
                .build();
    }

    private static GlobalParameter parameter(String key, String name) {
        return GlobalParameter.builder().paramKey(key).name(name).build();
    }

    private static ParameterDefinition definition(String key, String createdBy) {
        return ParameterDefinition.builder()
                .paramKey(key)
                .name("Characters per unit")
                .ownerMicroservice("T10_ROADMAP")
                .parameterType("COURSE")
                .valueType("INTEGER")
                .defaultValue(250)
                .status("ACTIVE")
                .createdBy(createdBy)
                .build();
    }

    @Test
    @DisplayName("findAuditEvents tells the creation of a definition from a change of a seeded parameter")
    void findAuditEvents_firstVersions_tellCreationsFromSeeds() {
        // GIVEN: PAR-30 was created from the catalogue, PAR-01 was seeded by a migration
        GlobalParameterHistory createdV1 = version("PAR-30", 1, 250, LocalDateTime.of(2026, 10, 6, 15, 29, 0));
        GlobalParameterHistory createdV2 = version("PAR-30", 2, 300);
        GlobalParameterHistory seededV1 = version("PAR-01", 1, 10, LocalDateTime.of(2026, 10, 6, 15, 28, 0));
        givenHistory(List.of(createdV2, createdV1, seededV1), 3);
        when(historyRepository.findPreviousVersionsOf(any())).thenReturn(List.of(createdV1));
        when(definitionRepository.findAllById(any())).thenReturn(List.of(
                definition("PAR-30", "usr-admin-1"), definition("PAR-01", "SYSTEM_SEED")));

        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventType, AuditEntryDto::getEntityType)
                .containsExactly(
                        tuple("PARAMETER_CHANGED", "GLOBAL_PARAMETER"),
                        tuple("PARAMETER_DEFINITION_CREATED", "PARAMETER_DEFINITION"),
                        tuple("PARAMETER_CHANGED", "GLOBAL_PARAMETER"));
        assertThat(page.getItems().get(0).getOldValue()).isEqualTo(250);
        assertThat(page.getItems().get(1).getOldValue()).isNull();
    }

    @Test
    @DisplayName("findAuditEvents with only the creation event type still reads the history")
    void findAuditEvents_definitionCreatedEventType_readsHistory() {
        // GIVEN
        givenHistory(List.of(), 0);
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("PARAMETER_DEFINITION_CREATED")).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).isEmpty();
        capturedPageable();
    }

    @Test
    @DisplayName("findAuditEvents with only PARAMETER_CHANGED does not read the definitions")
    void findAuditEvents_onlyChanges_skipsTheDefinitionLookup() {
        // GIVEN
        givenHistory(List.of(row()), 1);
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("PARAMETER_CHANGED")).build();

        // WHEN
        service.findAuditEvents(query);

        // THEN
        verify(definitionRepository, never()).findAllById(any());
        verify(historyRepository).findPreviousVersionsOf(any());
        verify(parameterRepository).findByParamKeyIn(any());
    }

    @Test
    @DisplayName("findAuditEvents with only PARAMETER_DEFINITION_CREATED does not read previous versions or names")
    void findAuditEvents_onlyCreations_skipsThePreviousVersionAndNameLookups() {
        // GIVEN
        givenHistory(List.of(row()), 1);
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("PARAMETER_DEFINITION_CREATED")).build();

        // WHEN
        service.findAuditEvents(query);

        // THEN
        verify(definitionRepository).findAllById(any());
        verify(historyRepository, never()).findPreviousVersionsOf(any());
        verify(parameterRepository, never()).findByParamKeyIn(any());
    }

    @SuppressWarnings("unchecked")
    private Pageable capturedPageable() {
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(historyRepository).findAll(any(Specification.class), captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private void givenHistory(List<GlobalParameterHistory> rows, long total) {
        when(historyRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> {
                    Pageable pageable = invocation.getArgument(1);
                    Page<GlobalParameterHistory> page = new PageImpl<>(rows, pageable, total);
                    return page;
                });
    }

    @Test
    @DisplayName("findAuditEvents maps each history row through the audit entry mapper")
    void findAuditEvents_withOneRow_mapsTheRowThroughTheMapper() {
        // GIVEN
        GlobalParameterHistory row = row();
        givenHistory(List.of(row), 1);

        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN
        verify(auditEntryMapper).toEntry(row, null, null);
        assertThat(page.getItems()).hasSize(1);
        AuditEntryDto entry = page.getItems().get(0);
        assertThat(entry.getEventId()).isEqualTo(ROW_ID.toString());
        assertThat(entry.getEventType()).isEqualTo("PARAMETER_CHANGED");
        assertThat(page.getTotal()).isEqualTo(1L);
        assertThat(page.getNextOffset()).isNull();
    }

    @Test
    @DisplayName("findAuditEvents pairs each row with the highest earlier version of its parameter")
    void findAuditEvents_severalVersions_pairsEachRowWithThePreviousOne() {
        // GIVEN: PAR-13 skips versions 2 and 4; the query answers the version
        // before each page row, so v3 is the one before v5 and v1 before v3
        GlobalParameterHistory par13v5 = version("PAR-13", 5, 25);
        GlobalParameterHistory par13v3 = version("PAR-13", 3, 15);
        GlobalParameterHistory par13v1 = version("PAR-13", 1, 5);
        GlobalParameterHistory par01v1 = version("PAR-01", 1, Map.of("easy", 10));
        givenHistory(List.of(par13v5, par13v3, par01v1), 3);
        when(historyRepository.findPreviousVersionsOf(any())).thenReturn(List.of(par13v3, par13v1));
        when(parameterRepository.findByParamKeyIn(any())).thenReturn(List.of(
                parameter("PAR-13", "Tiempo maximo por desafio")));

        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEntityKey, AuditEntryDto::getOldValue,
                        AuditEntryDto::getNewValue, AuditEntryDto::getSummaryLabel)
                .containsExactly(
                        tuple("PAR-13", 15, 25, "Tiempo maximo por desafio"),
                        tuple("PAR-13", 5, 15, "Tiempo maximo por desafio"),
                        tuple("PAR-01", null, Map.of("easy", 10), "PAR-01"));
    }

    @Test
    @DisplayName("findAuditEvents asks once for the previous versions of the page rows and their names")
    @SuppressWarnings("unchecked")
    void findAuditEvents_pageRows_queriesPreviousVersionsAndNamesOnce() {
        // GIVEN
        List<GlobalParameterHistory> rows = List.of(
                version("PAR-13", 2, 7), version("PAR-13", 1, 5), version("PAR-01", 1, 3));
        givenHistory(rows, 3);

        // WHEN
        service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN: the previous versions are asked for the rows of the page only
        ArgumentCaptor<Collection<UUID>> rowIds = ArgumentCaptor.forClass(Collection.class);
        ArgumentCaptor<Collection<String>> parameterKeys = ArgumentCaptor.forClass(Collection.class);
        verify(historyRepository).findPreviousVersionsOf(rowIds.capture());
        verify(parameterRepository).findByParamKeyIn(parameterKeys.capture());
        assertThat(rowIds.getValue()).containsExactlyInAnyOrderElementsOf(
                rows.stream().map(GlobalParameterHistory::getId).toList());
        assertThat(parameterKeys.getValue()).containsExactlyInAnyOrder("PAR-13", "PAR-01");
    }

    @Test
    @DisplayName("findAuditEvents with an empty page does not look up versions or names")
    void findAuditEvents_emptyPage_skipsTheLookups() {
        // GIVEN
        givenHistory(List.of(), 0);

        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN
        assertThat(page.getItems()).isEmpty();
        verify(historyRepository, never()).findPreviousVersionsOf(any());
        verifyNoInteractions(parameterRepository);
    }

    @Test
    @DisplayName("findAuditEvents points next_offset to the following page while rows remain")
    void findAuditEvents_moreRowsThanThePage_returnsNextOffset() {
        // GIVEN
        givenHistory(List.of(row(), row(), row()), 5);
        AuditQueryDto query = AuditQueryDto.builder().limit(2).offset(1).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getNextOffset()).isEqualTo(3);
        assertThat(page.getTotal()).isEqualTo(5L);
    }

    @Test
    @DisplayName("findAuditEvents asks for the newest changes first with a stable order")
    void findAuditEvents_anyQuery_sortsNewestFirst() {
        // GIVEN
        givenHistory(List.of(), 0);

        // WHEN
        service.findAuditEvents(AuditQueryDto.builder().build());

        // THEN
        Sort sort = capturedPageable().getSort();
        assertThat(sort.getOrderFor("updatedAt")).isEqualTo(Sort.Order.desc("updatedAt"));
        assertThat(sort.getOrderFor("version")).isEqualTo(Sort.Order.desc("version"));
        assertThat(sort.getOrderFor("id")).isEqualTo(Sort.Order.desc("id"));
    }

    @ParameterizedTest(name = "limit={0}, offset={1} reads a window of {2} rows from {3}")
    @CsvSource(nullValues = "null", value = {
            "null, null, 50, 0",
            "0, -5, 50, 0",
            "1, 7, 8, 0",
            "100, 40, 140, 0",
            "250, 0, 100, 0"})
    @DisplayName("findAuditEvents normalizes limit and offset like the T01 client did")
    void findAuditEvents_limitAndOffset_areNormalized(Integer limit, Integer offset, int pageSize, long start) {
        // GIVEN
        givenHistory(List.of(), 0);
        AuditQueryDto query = AuditQueryDto.builder().limit(limit).offset(offset).build();

        // WHEN
        service.findAuditEvents(query);

        // THEN
        Pageable pageable = capturedPageable();
        assertThat(pageable.getPageSize()).isEqualTo(pageSize);
        assertThat(pageable.getOffset()).isEqualTo(start);
    }

    @Test
    @DisplayName("findAuditEvents with only other event types returns an empty page without reading the history")
    void findAuditEvents_otherEventTypes_returnsEmptyPage() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("MODEL_CHANGED", "ADMIN_ASSIGNED")).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.getNextOffset()).isNull();
        verifyNoInteractions(historyRepository);
    }

    @Test
    @DisplayName("findAuditEvents reads the history when PARAMETER_CHANGED is among several event types")
    void findAuditEvents_parameterChangedAmongSeveralTypes_readsHistory() {
        // GIVEN: the front sent two types; the second one has no rows yet
        givenHistory(List.of(row()), 1);
        AuditQueryDto query = AuditQueryDto.builder()
                .eventType(List.of("ADMIN_ASSIGNED", " PARAMETER_CHANGED "))
                .build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).hasSize(1);
        assertThat(page.getTotal()).isEqualTo(1L);
    }

    @ParameterizedTest(name = "eventType {0} applies no filter")
    @MethodSource("emptyEventTypeFilters")
    @DisplayName("findAuditEvents without a usable event type reads the whole history")
    void findAuditEvents_noUsableEventType_readsTheWholeHistory(List<String> eventTypes) {
        // GIVEN
        givenHistory(List.of(row()), 1);
        AuditQueryDto query = AuditQueryDto.builder().eventType(eventTypes).build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).hasSize(1);
    }

    static Stream<List<String>> emptyEventTypeFilters() {
        return Stream.of(null, List.of(), Arrays.asList(" ", null, ""));
    }
}
