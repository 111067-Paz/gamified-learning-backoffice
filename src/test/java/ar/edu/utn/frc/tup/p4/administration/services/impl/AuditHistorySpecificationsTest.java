package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.OrganizationParameterHistory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Root;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The order by entity name only touches the row query, never the count query. */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("AuditHistorySpecifications: order by the name the audit row shows")
class AuditHistorySpecificationsTest {

    private static final UUID ORGANIZATION = UUID.fromString("33333333-3333-4333-8333-333333333333");

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private Root<OrganizationParameterHistory> root;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private CriteriaQuery<Object> query;

    @Mock(answer = Answers.RETURNS_DEEP_STUBS)
    private CriteriaBuilder builder;

    @Test
    @DisplayName("orderedByEntityName on the count query sets no order and no condition")
    void orderedByEntityName_countQuery_setsNoOrder() {
        // GIVEN
        doReturn(Long.class).when(query).getResultType();

        // WHEN
        Specification<OrganizationParameterHistory> specification =
                AuditHistorySpecifications.orderedByEntityName(ORGANIZATION, false);

        // THEN
        assertThat(specification.toPredicate(root, query, builder)).isNull();
        verify(query, never()).orderBy(any(Order.class));
        verify(query, never()).orderBy(any(List.class));
    }

    @Test
    @DisplayName("orderedByEntityName on the row query orders by name, then newest change, version and id")
    void orderedByEntityName_rowQuery_ordersByNameThenTheDefaultTieBreak() {
        // GIVEN
        doReturn(OrganizationParameterHistory.class).when(query).getResultType();
        Order byName = mock(Order.class);
        Order byInstant = mock(Order.class);
        Order byVersion = mock(Order.class);
        Order byId = mock(Order.class);
        when(builder.asc(any())).thenReturn(byName);
        when(builder.desc(any())).thenReturn(byInstant, byVersion, byId);

        // WHEN
        Specification<OrganizationParameterHistory> specification =
                AuditHistorySpecifications.orderedByEntityName(ORGANIZATION, false);
        Object predicate = specification.toPredicate(root, query, builder);

        // THEN
        assertThat(predicate).isNull();
        ArgumentCaptor<Order> orders = ArgumentCaptor.forClass(Order.class);
        verify(query).orderBy(orders.capture(), orders.capture(), orders.capture(), orders.capture());
        assertThat(orders.getAllValues()).containsExactly(byName, byInstant, byVersion, byId);
    }

    @Test
    @DisplayName("orderedByEntityName descending asks for the name in descending order")
    void orderedByEntityName_descending_ordersTheNameDescending() {
        // GIVEN
        doReturn(OrganizationParameterHistory.class).when(query).getResultType();
        Order descendingName = mock(Order.class);
        when(builder.desc(any())).thenReturn(descendingName);

        // WHEN
        AuditHistorySpecifications.orderedByEntityName(ORGANIZATION, true).toPredicate(root, query, builder);

        // THEN the name and the three tie-breaks are all descending
        verify(builder, never()).asc(any());
        verify(query).orderBy(descendingName, descendingName, descendingName, descendingName);
    }
}
