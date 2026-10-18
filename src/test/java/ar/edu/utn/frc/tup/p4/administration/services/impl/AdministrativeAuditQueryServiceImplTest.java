package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.mappers.AuditEntryMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.configs.OrganizationContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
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

    @Spy
    private AuditEntryMapper auditEntryMapper = new AuditEntryMapper();

    @InjectMocks
    private AdministrativeAuditQueryServiceImpl service;

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("Organization audit cannot disclose platform parameter history")
    void findAuditEvents_organizationContext_returnsNoPlatformHistory() {
        // GIVEN
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, UUID.randomUUID().toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        // WHEN
        AuditPageDto page = service.findAuditEvents(null);

        // THEN
        assertThat(page.getItems()).isEmpty();
        verifyNoInteractions(historyRepository);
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
        verify(auditEntryMapper).toEntry(row);
        assertThat(page.getItems()).hasSize(1);
        AuditEntryDto entry = page.getItems().get(0);
        assertThat(entry.getEventId()).isEqualTo(ROW_ID.toString());
        assertThat(entry.getEventType()).isEqualTo("PARAMETER_CHANGED");
        assertThat(page.getTotal()).isEqualTo(1L);
        assertThat(page.getNextOffset()).isNull();
    }

    @Test
    @DisplayName("findAuditEvents points next_offset to the following page while rows remain")
    void findAuditEvents_moreRowsThanThePage_returnsNextOffset() {
        // GIVEN
        givenHistory(List.of(row(), row()), 5);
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

    @ParameterizedTest(name = "limit={0}, offset={1} reads {2} rows from {3}")
    @CsvSource(nullValues = "null", value = {
            "null, null, 50, 0",
            "0, -5, 50, 0",
            "1, 7, 1, 7",
            "100, 40, 100, 40",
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
    @DisplayName("findAuditEvents with another event type returns an empty page without reading the history")
    void findAuditEvents_otherEventType_returnsEmptyPage() {
        // GIVEN
        AuditQueryDto query = AuditQueryDto.builder().eventType("MODEL_CHANGED").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.getNextOffset()).isNull();
        verifyNoInteractions(historyRepository);
    }

    @Test
    @DisplayName("findAuditEvents with the PARAMETER_CHANGED event type reads the history")
    void findAuditEvents_parameterChangedEventType_readsHistory() {
        // GIVEN
        givenHistory(List.of(row()), 1);
        AuditQueryDto query = AuditQueryDto.builder().eventType(" PARAMETER_CHANGED ").build();

        // WHEN
        AuditPageDto page = service.findAuditEvents(query);

        // THEN
        assertThat(page.getItems()).hasSize(1);
    }
}
