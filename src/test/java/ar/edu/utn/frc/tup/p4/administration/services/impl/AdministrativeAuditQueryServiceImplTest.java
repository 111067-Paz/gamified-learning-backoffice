package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditHistoryPager.Candidate;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditHistoryPager.Selection;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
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
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Tests query normalization and response mapping with all collaborators mocked. */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("Administrative audit query service")
class AdministrativeAuditQueryServiceImplTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 10, 1, 12, 0);
    private static final UUID ID = UUID.fromString("7f6b4a52-2b8e-4c0f-9a51-6d0c0b2f1a10");

    @Mock
    private AuditHistoryPager pager;
    @Mock
    private OrganizationParameterHistoryRepository organizationHistoryRepository;
    @Mock
    private AuditEntryMapper auditEntryMapper;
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
    @DisplayName("Unknown event types skip paging and mapping")
    void findAuditEvents_otherTypes_skipsBothSources() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().eventType(List.of("MODEL_CHANGED")).build();
        // WHEN
        AuditPageDto page = service.findAuditEvents(query);
        // THEN
        assertThat(page.getItems()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.getNextOffset()).isNull();
        verifyNoInteractions(pager, organizationHistoryRepository, auditEntryMapper);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null,null,50,0", "0,-1,50,0", "1,1,1,1", "250,0,100,0"})
    @DisplayName("Limits and offsets are normalized before requesting a window")
    void findAuditEvents_invalidWindow_normalizesBounds(Integer limit, Integer offset, int size, int start) {
        // GIVEN
        GlobalParameterHistory row = GlobalParameterHistory.builder().id(ID).paramKey("PAR-01").version(1).build();
        List<Candidate> rows = start == 0 ? List.of(new Candidate(row, null)) : List.of();
        when(pager.select(any(), any(), isNull(), isNull(), eq(start), eq(size)))
                .thenReturn(new Selection(rows, 1, true));
        if (start == 0) {
            when(auditEntryMapper.toEntry(eq(row), isNull(), isNull()))
                    .thenReturn(AuditEntryDto.builder().eventId("CHANGE").build());
        }
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().limit(limit).offset(offset).build());
        // THEN
        assertThat(page.getItems()).hasSize(start == 0 ? 1 : 0);
        assertThat(page.getTotal()).isEqualTo(1L);
        verify(pager).select(any(), eq(TestOrganizations.ORGANIZATION_ID), isNull(), isNull(), eq(start), eq(size));
        if (start > 0) {
            verifyNoInteractions(organizationHistoryRepository, auditEntryMapper);
        }
    }

    @Test
    @DisplayName("Null queries select a default empty page without predecessor or mapper calls")
    void findAuditEvents_nullQuery_usesDefaults() {
        // GIVEN
        when(pager.select(any(), any(), isNull(), isNull(), eq(0), eq(50)))
                .thenReturn(new Selection(List.of(), 0, true));
        // WHEN
        AuditPageDto page = service.findAuditEvents(null);
        // THEN
        assertThat(page.getItems()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.isSortApplied()).isTrue();
        assertThat(page.getNextOffset()).isNull();
        verifyNoInteractions(organizationHistoryRepository, auditEntryMapper);
    }

    @Test
    @DisplayName("A history row retains its immediately previous value and organization-owned name")
    void findAuditEvents_historyRow_usesTenantPredecessorAndName() {
        // GIVEN
        GlobalParameterHistory row = GlobalParameterHistory.builder().id(ID).paramKey("PAR-01").version(3).build();
        Candidate candidate = new Candidate(row, null);
        when(pager.select(any(), any(), isNull(), isNull(), eq(0), eq(50)))
                .thenReturn(new Selection(List.of(candidate), 1, true));
        when(pager.parameterNames(TestOrganizations.ORGANIZATION_ID, List.of(candidate)))
                .thenReturn(Map.of("PAR-01", "Own name"));
        when(organizationHistoryRepository.findPreviousVersionsOf(TestOrganizations.ORGANIZATION_ID, List.of(ID)))
                .thenReturn(List.of(previous(1), previous(2), previous(3)));
        when(auditEntryMapper.toEntry(eq(row), any(), eq("Own name")))
                .thenReturn(AuditEntryDto.builder().eventId("CHANGE").build());
        // WHEN
        AuditPageDto page = service.findAuditEvents(null);
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("CHANGE");
        verify(auditEntryMapper).toEntry(eq(row), argThat(prior -> prior.getVersion() == 2), eq("Own name"));
        assertThat(page.getNextOffset()).isNull();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"3,0,1,true", "1,0,null,false", "3,2,null,true", "10,2,3,true"})
    @DisplayName("Creation pages preserve cardinality, continuation and sort status without reading predecessors")
    void findAuditEvents_creationPage_preservesMetadata(long total, int offset, Integer next, boolean applied) {
        // GIVEN
        OrganizationParameterDefinition definition = new OrganizationParameterDefinition();
        Candidate candidate = new Candidate(null, definition);
        when(pager.select(any(), any(), eq("needle"), eq("actor_name"), eq(offset), eq(1)))
                .thenReturn(new Selection(List.of(candidate), total, applied));
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(definition))
                .thenReturn(AuditEntryDto.builder().eventId("CREATION").build());
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder().q("needle").sort("actor_name")
                .offset(offset).limit(1).build());
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("CREATION");
        assertThat(page.getTotal()).isEqualTo(total);
        assertThat(page.getNextOffset()).isEqualTo(next);
        assertThat(page.isSortApplied()).isEqualTo(applied);
        verifyNoInteractions(organizationHistoryRepository);
    }

    @Test
    @DisplayName("Only selected history rows are mapped while creation order is preserved")
    void findAuditEvents_mixedPage_mapsOnlySelectedHistory() {
        // GIVEN
        GlobalParameterHistory row = GlobalParameterHistory.builder().id(ID).paramKey("oldest").version(1).build();
        OrganizationParameterDefinition definition = new OrganizationParameterDefinition();
        List<Candidate> rows = List.of(new Candidate(null, definition), new Candidate(row, null));
        when(pager.select(any(), any(), isNull(), eq("occurred_at,desc"), eq(1), eq(2)))
                .thenReturn(new Selection(rows, 3, true));
        when(auditEntryMapper.toEntry(eq(row), isNull(), isNull()))
                .thenReturn(AuditEntryDto.builder().eventId("oldest").build());
        when(auditEntryMapper.toOrganizationDefinitionCreatedEntry(definition))
                .thenReturn(AuditEntryDto.builder().eventId("middle").build());
        // WHEN
        AuditPageDto page = service.findAuditEvents(AuditQueryDto.builder()
                .sort("occurred_at,desc").offset(1).limit(2).build());
        // THEN
        assertThat(page.getItems()).extracting(AuditEntryDto::getEventId).containsExactly("middle", "oldest");
        assertThat(page.getNextOffset()).isNull();
        verify(pager).parameterNames(TestOrganizations.ORGANIZATION_ID, rows);
        verify(organizationHistoryRepository).findPreviousVersionsOf(TestOrganizations.ORGANIZATION_ID, List.of(ID));
    }

    private static OrganizationParameterHistory previous(int version) {
        return OrganizationParameterHistory.builder().id(ID).paramKey("PAR-01").version(version)
                .updatedAt(BASE).build();
    }
}
