package ar.edu.utn.frc.tup.p4.administration.services.impl;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks how the sort parameter of GET /audit becomes the order of the query, and which
 * values the query accepts.
 */
@Tag("unit")
class AuditSortResolverTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @DisplayName("Without a sort the history is newest first")
    void resolve_nullOrBlank_returnsNewestFirst() {
        // GIVEN / WHEN / THEN
        assertThat(AuditSortResolver.resolve(null)).isEqualTo(AuditSortResolver.NEWEST_FIRST);
        assertThat(AuditSortResolver.resolve("  ")).isEqualTo(AuditSortResolver.NEWEST_FIRST);
    }

    @Test
    @DisplayName("A field without direction is ascending, and the newest change breaks the ties")
    void resolve_fieldOnly_isAscendingWithNewestFirstTieBreak() {
        // GIVEN / WHEN
        Sort sort = AuditSortResolver.resolve("entity_key");

        // THEN
        assertThat(sort.stream().map(order -> order.getProperty() + ":" + order.getDirection()).toList())
                .containsExactly("paramKey:ASC", "updatedAt:DESC", "version:DESC", "id:DESC");
    }

    @Test
    @DisplayName("Sorting by the instant does not repeat it as a tie-break")
    void resolve_occurredAt_doesNotRepeatTheInstant() {
        // GIVEN / WHEN
        Sort ascending = AuditSortResolver.resolve("occurred_at,asc");
        Sort descending = AuditSortResolver.resolve("occurred_at,desc");

        // THEN
        assertThat(ascending.stream().map(order -> order.getProperty() + ":" + order.getDirection()).toList())
                .containsExactly("updatedAt:ASC", "version:DESC", "id:DESC");
        assertThat(descending.stream().map(order -> order.getProperty() + ":" + order.getDirection()).toList())
                .containsExactly("updatedAt:DESC", "version:DESC", "id:DESC");
    }

    @Test
    @DisplayName("The direction is read ignoring case")
    void resolve_descendingInCapitals_isDescending() {
        // GIVEN / WHEN
        Sort sort = AuditSortResolver.resolve("entity_key,DESC");

        // THEN
        assertThat(sort.getOrderFor("paramKey")).isNotNull();
        assertThat(sort.getOrderFor("paramKey").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    @DisplayName("The query accepts all six sortable fields and rejects actor_id")
    void query_sortValues_areValidatedByThePattern() {
        // GIVEN / WHEN / THEN
        assertThat(violationsOfSort("occurred_at")).isEmpty();
        assertThat(violationsOfSort("entity_key,asc")).isEmpty();
        assertThat(violationsOfSort("actor_name,desc")).isEmpty();
        assertThat(violationsOfSort("event_type,asc")).isEmpty();
        assertThat(violationsOfSort("entity_type,desc")).isEmpty();
        assertThat(violationsOfSort("actor_id,desc")).isNotEmpty();
        // The resolver reads any case, so the query must let it through (a client may send DESC)
        assertThat(violationsOfSort("ENTITY_KEY,DESC")).isEmpty();
        assertThat(violationsOfSort("summary_label")).isNotEmpty();
        assertThat(violationsOfSort("entity_key,up")).isNotEmpty();
        assertThat(violationsOfSort("entity_key,asc,desc")).isNotEmpty();
    }

    @Test
    @DisplayName("entity_name is accepted by the query in any case and with a direction")
    void query_entityName_isValidated() {
        // GIVEN / WHEN / THEN
        assertThat(violationsOfSort("entity_name")).isEmpty();
        assertThat(violationsOfSort("entity_name,asc")).isEmpty();
        assertThat(violationsOfSort("ENTITY_NAME,DESC")).isEmpty();
        assertThat(violationsOfSort("entity_names")).isNotEmpty();
        assertThat(violationsOfSort("entity_name,up")).isNotEmpty();
    }

    @Test
    @DisplayName("A blank sort is accepted by the query and keeps the default order")
    void query_blankSort_isValid() {
        // GIVEN / WHEN / THEN
        assertThat(violationsOfSort("")).isEmpty();
        assertThat(violationsOfSort("   ")).isEmpty();
        assertThat(AuditSortResolver.resolve("")).isEqualTo(AuditSortResolver.NEWEST_FIRST);
    }

    @Test
    @DisplayName("The message of a bad sort lists the six fields as they travel")
    void query_badSort_namesTheAllowedFields() {
        // GIVEN / WHEN
        Set<ConstraintViolation<AuditQueryDto>> violations = violationsOfSort("summary_label");

        // THEN
        assertThat(violations).singleElement().extracting(ConstraintViolation::getMessage).isEqualTo(
                "sort must be one of occurred_at, entity_key, entity_name, actor_name, event_type or entity_type, "
                        + "optionally followed by ,asc or ,desc");
    }

    @Test
    @DisplayName("entity_name leaves the pageable unsorted: the specification orders by the name in the query")
    void resolve_entityName_isUnsortedBecauseTheSpecificationOrders() {
        // GIVEN / WHEN / THEN
        assertThat(AuditSortResolver.resolve("entity_name")).isEqualTo(Sort.unsorted());
        assertThat(AuditSortResolver.resolve("ENTITY_NAME,desc")).isEqualTo(Sort.unsorted());
    }

    @Test
    @DisplayName("Only entity_name asks for the name order, in any case")
    void ordersByEntityName_eachValue_isTrueOnlyForTheName() {
        // GIVEN / WHEN / THEN
        assertThat(AuditSortResolver.ordersByEntityName("entity_name")).isTrue();
        assertThat(AuditSortResolver.ordersByEntityName(" Entity_Name,DESC ")).isTrue();
        assertThat(AuditSortResolver.ordersByEntityName("entity_key")).isFalse();
        assertThat(AuditSortResolver.ordersByEntityName("")).isFalse();
        assertThat(AuditSortResolver.ordersByEntityName(null)).isFalse();
    }

    @Test
    @DisplayName("The direction is descending only when desc is asked, in any case")
    void isDescending_eachValue_isTrueOnlyForDesc() {
        // GIVEN / WHEN / THEN
        assertThat(AuditSortResolver.isDescending("entity_name,desc")).isTrue();
        assertThat(AuditSortResolver.isDescending("entity_name,DESC")).isTrue();
        assertThat(AuditSortResolver.isDescending("entity_name,asc")).isFalse();
        assertThat(AuditSortResolver.isDescending("entity_name")).isFalse();
        assertThat(AuditSortResolver.isDescending(null)).isFalse();
        assertThat(AuditSortResolver.isDescending(" ")).isFalse();
    }

    @Test
    @DisplayName("The free text is limited to 100 characters")
    void query_textOverTheLimit_isRejected() {
        // GIVEN
        AuditQueryDto longText = AuditQueryDto.builder().q("a".repeat(AuditQueryDto.MAX_TEXT_LENGTH + 1)).build();
        AuditQueryDto maxText = AuditQueryDto.builder().q("a".repeat(AuditQueryDto.MAX_TEXT_LENGTH)).build();

        // WHEN / THEN
        assertThat(validator.validate(longText)).hasSize(1);
        assertThat(validator.validate(maxText)).isEmpty();
    }

    private Set<ConstraintViolation<AuditQueryDto>> violationsOfSort(String sort) {
        return validator.validate(AuditQueryDto.builder().sort(sort).build());
    }
}
