package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditHistoryPager.Selection;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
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
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit tests of filtering, merging and paging both organization-owned audit sources. */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@SuppressWarnings("unchecked")
@DisplayName("Audit history pager")
class AuditHistoryPagerTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0);
    private static final UUID ID = UUID.fromString("7f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10");

    @Mock
    private OrganizationParameterHistoryRepository organizationHistoryRepository;
    @Mock
    private GlobalParameterRepository parameterRepository;
    @Mock
    private OrganizationParameterDefinitionRepository organizationDefinitionRepository;
    @Mock
    private AuditActorNameLookup actorNameLookup;
    @InjectMocks
    private AuditHistoryPager pager;

    @Test
    @DisplayName("Default changes-only order pages in the database and never loads all rows")
    void findAuditEvents_defaultChangesOnly_usesBoundedDatabasePage() {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE);
        when(organizationHistoryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(change), PageRequest.of(0, 2), 10));
        // WHEN
        Selection page = select(AuditQueryDto.builder()
                .eventType(List.of("PARAMETER_CHANGED")).offset(2).limit(2).build());
        // THEN
        assertThat(page.getTotal()).isEqualTo(10);
        verify(organizationHistoryRepository).findAll(any(Specification.class),
                argThat((Pageable request) -> request.isPaged() && request.getPageSize() == 2
                        && request.getOffset() == 2));
        verify(organizationHistoryRepository, never()).findAll(any(Specification.class));
        verifyNoInteractions(actorNameLookup);
    }

    @Test
    @DisplayName("Occurred-at merge crosses a page boundary with bounded source prefixes and page-only metadata")
    void findAuditEvents_occurredAtOffset_mergesBoundedPrefixes() {
        // GIVEN
        OrganizationParameterHistory newest = history("newest", 3, BASE.plusDays(3));
        OrganizationParameterHistory oldest = history("oldest", 2, BASE);
        oldest.setId(UUID.randomUUID());
        OrganizationParameterDefinition middle = definition("middle", "Middle", BASE.plusDays(2));
        givenSources(List.of(newest, oldest), List.of(middle));
        // WHEN
        Selection page = select(AuditQueryDto.builder()
                .sort("occurred_at,desc").offset(1).limit(2).build());
        // THEN
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly("middle", "oldest");
        assertThat(page.getTotal()).isEqualTo(3);
        verify(organizationHistoryRepository).findAll(any(Specification.class),
                argThat((Pageable request) -> request.getOffset() == 0 && request.getPageSize() == 3));
        verify(organizationDefinitionRepository).findAll(any(Specification.class),
                argThat((Pageable request) -> request.getOffset() == 0 && request.getPageSize() == 3));
        verify(organizationHistoryRepository, never()).findAll(any(Specification.class));
        verify(organizationDefinitionRepository, never()).findAll(any(Specification.class));
    }

    @Test
    @DisplayName("An empty filtered history skips predecessor and metadata queries")
    void findAuditEvents_emptySources_returnsEmptyPage() {
        // GIVEN / WHEN
        givenSources(List.of(), List.of());
        Selection page = select(null);
        // THEN
        assertThat(page.getRows()).isEmpty();
        assertThat(page.getTotal()).isZero();
        verifyNoInteractions(parameterRepository);
        assertThat(page.isSortApplied()).isTrue();
        verifyNoInteractions(actorNameLookup);
    }

    @ParameterizedTest
    @CsvSource({"event_type,asc,PAR-01,org.limit", "event_type,desc,org.limit,PAR-01",
            "entity_type,asc,PAR-01,org.limit", "entity_type,desc,org.limit,PAR-01"})
    @DisplayName("Source constants are ordered across the complete merge before pagination")
    void findAuditEvents_sourceSort_pagesTheMergedOrder(String field, String direction, String first, String second) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        givenSources(List.of(change), List.of(creation));
        // WHEN
        Selection pageOne = select(AuditQueryDto.builder()
                .sort(field + "," + direction).limit(1).build());
        Selection pageTwo = select(AuditQueryDto.builder()
                .sort(field + "," + direction).limit(1).offset(1).build());
        // THEN
        assertThat(pageOne.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly(first);
        assertThat(pageTwo.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly(second);
        assertThat(pageOne.getTotal()).isEqualTo(2L);
    }

    @ParameterizedTest
    @CsvSource({"event_type,asc,PAR-01,org.limit", "event_type,desc,org.limit,PAR-01",
            "entity_type,asc,PAR-01,org.limit", "entity_type,desc,org.limit,PAR-01"})
    @DisplayName("Constant source order crosses the boundary within one page")
    void findAuditEvents_sourceSortOffset_concatenatesDatabaseWindows(String field, String direction,
                                                                       String first, String second) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        givenSources(List.of(change, change), List.of(creation, creation));
        // WHEN
        Selection page = select(AuditQueryDto.builder()
                .sort(field + "," + direction).offset(1).limit(2).build());
        // THEN
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly(first, second);
        assertThat(page.getTotal()).isEqualTo(4);
        verify(organizationHistoryRepository, never()).findAll(any(Specification.class));
        verify(organizationDefinitionRepository, never()).findAll(any(Specification.class));
    }

    @ParameterizedTest
    @CsvSource({"occurred_at,asc,org.limit,PAR-01", "occurred_at,desc,PAR-01,org.limit",
            "entity_key,asc,PAR-01,org.limit", "entity_key,desc,org.limit,PAR-01",
            "entity_name,asc,org.limit,PAR-01", "entity_name,desc,PAR-01,org.limit"})
    @DisplayName("Existing sort fields order both sources before slicing")
    void findAuditEvents_existingSorts_preservesOrdering(String field, String direction, String first, String second) {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE.plusDays(1));
        OrganizationParameterDefinition creation = definition("org.limit", "alpha", BASE);
        givenSources(List.of(change), List.of(creation));
        if ("entity_name".equals(field)) {
            when(parameterRepository.findByParamKeyIn(any())).thenReturn(List.of(
                    GlobalParameter.builder().paramKey("PAR-01").name("Zeta").build()));
        }
        // WHEN
        Selection page = select(AuditQueryDto.builder().sort(field + "," + direction).build());
        // THEN
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly(first, second);
    }

    @Test
    @DisplayName("A creation-only filter never queries organization history")
    void findAuditEvents_creationFilter_readsOnlyDefinitions() {
        // GIVEN
        OrganizationParameterDefinition creation = definition("org.limit", "Limit", BASE);
        givenSources(List.of(), List.of(creation));
        // WHEN
        Selection page = select(AuditQueryDto.builder()
                .eventType(List.of("PARAMETER_DEFINITION_CREATED")).build());
        // THEN
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly("org.limit");
        verifyNoInteractions(organizationHistoryRepository);
    }

    @Test
    @DisplayName("A changes-only filter never selects creation rows")
    void findAuditEvents_changeFilter_readsOnlyHistory() {
        // GIVEN
        OrganizationParameterHistory change = history("PAR-01", 3, BASE);
        givenSources(List.of(change), List.of());
        // WHEN
        Selection page = select(AuditQueryDto.builder()
                .eventType(List.of("PARAMETER_CHANGED")).build());
        // THEN
        assertThat(page.getRows()).hasSize(1);
    }

    private void givenSources(List<OrganizationParameterHistory> history,
                              List<OrganizationParameterDefinition> definitions) {
        lenient().when(organizationHistoryRepository.findAll(any(Specification.class))).thenReturn(history);
        lenient().when(organizationDefinitionRepository.findAll(any(Specification.class))).thenReturn(definitions);
        lenient().when(organizationHistoryRepository.count(any(Specification.class))).thenReturn((long) history.size());
        lenient().when(organizationDefinitionRepository.count(any(Specification.class)))
                .thenReturn((long) definitions.size());
        lenient().when(organizationHistoryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> pageOf(history, invocation.getArgument(1)));
        lenient().when(organizationDefinitionRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenAnswer(invocation -> pageOf(definitions, invocation.getArgument(1)));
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
        // WHEN
        Selection first = select(AuditQueryDto.builder()
                .sort("ACTOR_NAME," + direction).limit(1).build());
        Selection rest = select(AuditQueryDto.builder()
                .sort("actor_name," + direction).limit(2).offset(1).build());
        // THEN
        assertThat(first.isSortApplied()).isTrue();
        assertThat(first.getRows()).extracting(candidate -> candidate.getRow().getParamKey())
                .containsExactly("asc".equals(direction) ? "org.limit" : "PAR-01");
        assertThat(rest.getRows()).extracting(candidate -> candidate.getRow().getParamKey())
                .containsExactly("asc".equals(direction) ? "PAR-01" : "org.limit", "PAR-02");
        assertThat(first.getTotal()).isEqualTo(3L);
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
        givenSources(rows.reversed(), List.of(creation));
        if (applied) {
            when(actorNameLookup.namesOf(any(), eq(TestOrganizations.ORGANIZATION_ID)))
                    .thenReturn(Map.of("usr-admin", "Zeta", "usr-creator", "Alpha"));
        }
        // WHEN
        Selection page = select(AuditQueryDto.builder().sort("actor_name").limit(1).build());
        // THEN
        assertThat(page.getTotal()).isEqualTo((long) count);
        assertThat(page.isSortApplied()).isEqualTo(applied);
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey())
                .containsExactly(applied ? "org.limit" : "PAR-01");
        if (!applied) {
            assertThat(page.getRows().getFirst().getRow().getVersion()).isEqualTo(count - 1);
            verifyNoInteractions(actorNameLookup);
            verify(organizationHistoryRepository, never()).findAll(any(Specification.class));
            verify(organizationDefinitionRepository, never()).findAll(any(Specification.class));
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
        // WHEN
        Selection page = select(AuditQueryDto.builder().sort("actor_name,desc").build());
        // THEN
        assertThat(page.isSortApplied()).isFalse();
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly("PAR-01", "org.limit");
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
        // WHEN
        Selection page = select(AuditQueryDto.builder().sort("actor_name," + direction).build());
        // THEN
        assertThat(page.getRows()).extracting(candidate -> candidate.getRow().getParamKey()).containsExactly("org.limit", "PAR-01");
    }

    @Test
    @DisplayName("Organization-owned names override the catalogue and only selected keys are read")
    void parameterNames_selectedRows_prefersOrganizationNames() {
        // GIVEN
        AuditHistoryPager.Candidate candidate = new AuditHistoryPager.Candidate(
                AuditHistoryPager.asHistory(history("PAR-01", 3, BASE)), null);
        when(parameterRepository.findByParamKeyIn(any())).thenReturn(List.of(
                GlobalParameter.builder().paramKey("PAR-01").name("Shared").build()));
        when(organizationDefinitionRepository.findAllByOrganizationIdAndParamKeyIn(
                TestOrganizations.ORGANIZATION_ID, List.of("PAR-01")))
                .thenReturn(List.of(definition("PAR-01", "Own name", BASE)));
        // WHEN
        Map<String, String> names = pager.parameterNames(TestOrganizations.ORGANIZATION_ID, List.of(candidate));
        // THEN
        assertThat(names).containsEntry("PAR-01", "Own name");
        verify(parameterRepository).findByParamKeyIn(argThat(keys -> keys.size() == 1 && keys.contains("PAR-01")));
    }

    private Selection select(AuditQueryDto query) {
        AuditQueryDto effective = query == null ? AuditQueryDto.builder().build() : query;
        AuditHistoryFilter filter = AuditHistoryFilter.of(effective.getResource(), effective.getActorId(),
                effective.getEventType(), effective.getFrom(), effective.getTo());
        return pager.select(filter, TestOrganizations.ORGANIZATION_ID, effective.getQ(), effective.getSort(),
                effective.getOffset() == null ? 0 : effective.getOffset(),
                effective.getLimit() == null ? 50 : effective.getLimit());
    }

    private static <T> PageImpl<T> pageOf(List<T> rows, Pageable pageable) {
        return new PageImpl<>(rows.stream().skip(pageable.getOffset()).limit(pageable.getPageSize()).toList(),
                pageable, rows.size());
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

}
