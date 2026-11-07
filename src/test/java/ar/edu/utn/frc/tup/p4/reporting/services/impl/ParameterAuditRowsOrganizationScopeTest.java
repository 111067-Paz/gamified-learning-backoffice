package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import ar.edu.utn.frc.tup.p4.administration.repositories.OrganizationParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AuditHistoryFilter;
import ar.edu.utn.frc.tup.p4.reporting.services.ExportNameResolver;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportEngineProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PARAMETERS_AUDIT export rows are scoped to the organization of the job")
class ParameterAuditRowsOrganizationScopeTest {

    private static final UUID ORG_B = UUID.fromString("20000000-0000-4000-8000-000000000002");

    @Mock
    private OrganizationParameterHistoryRepository organizationHistory;

    @Mock
    private ExportNameResolver nameResolver;

    private ParameterAuditRows rows;

    @BeforeEach
    void setUp() {
        rows = new ParameterAuditRows(organizationHistory, nameResolver,
                new ReportEngineProperties(), new ObjectMapper());
        lenient().when(organizationHistory.findAll(any(Specification.class), any(Sort.class)))
                .thenReturn(List.of(own("PAR-01", "b own change")));
    }

    @Test
    @DisplayName("an organization gets only the rows of its own history")
    void organization_getsOnlyItsOwnRows() {
        List<List<String>> result = rows.build(AuditHistoryFilter.NONE, ORG_B);

        assertEquals(1, result.size());
        assertEquals("PAR-01", result.get(0).get(0));
    }

    @Test
    @DisplayName("an export job without organization is rejected instead of reading any history")
    void withoutOrganization_isRejected() {
        assertThrows(NullPointerException.class, () -> rows.build(AuditHistoryFilter.NONE, null));
        verifyNoInteractions(organizationHistory);
    }

    @Test
    @DisplayName("a filter that asks only for creations reads no organizational change")
    void creationsOnly_readsNoOrganizationalRows() {
        AuditHistoryFilter creations = AuditHistoryFilter.of(null, null,
                List.of("PARAMETER_DEFINITION_CREATED"), null, null);

        List<List<String>> result = rows.build(creations, ORG_B);

        assertEquals(0, result.size());
        verify(organizationHistory, never()).findAll(any(Specification.class), any(Sort.class));
    }

    private static OrganizationParameterHistory own(String key, String value) {
        return OrganizationParameterHistory.builder().id(UUID.randomUUID()).organizationId(ORG_B).paramKey(key)
                .value(value).version(2).reason("own").updatedBy("SYSTEM_ALIGN")
                .updatedAt(LocalDateTime.of(2026, 2, 1, 0, 0)).build();
    }

    @Test
    @DisplayName("hasRows asks one existence query for the history of the organization")
    void hasRows_withChanges_asksExists() {
        when(organizationHistory.exists(any(Specification.class))).thenReturn(true);

        assertTrue(rows.hasRows(AuditHistoryFilter.NONE, ORG_B));
        assertTrue(rows.hasRows(null, ORG_B));
        verify(organizationHistory, never()).findAll(any(Specification.class), any(Sort.class));
    }

    @Test
    @DisplayName("hasRows is false when the history has nothing for the filter")
    void hasRows_nothingMatches_isFalse() {
        when(organizationHistory.exists(any(Specification.class))).thenReturn(false);

        assertFalse(rows.hasRows(AuditHistoryFilter.NONE, ORG_B));
    }

    @Test
    @DisplayName("hasRows reads nothing for a filter that asks only for creations")
    void hasRows_creationsOnly_readsNothing() {
        AuditHistoryFilter creations = AuditHistoryFilter.of(null, null,
                List.of("PARAMETER_DEFINITION_CREATED"), null, null);

        assertFalse(rows.hasRows(creations, ORG_B));
        verify(organizationHistory, never()).exists(any(Specification.class));
    }

    @Test
    @DisplayName("hasRows rejects a job without organization")
    void hasRows_withoutOrganization_isRejected() {
        assertThrows(NullPointerException.class, () -> rows.hasRows(AuditHistoryFilter.NONE, null));
        verifyNoInteractions(organizationHistory);
    }
}
