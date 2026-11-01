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
        Sort sort = AuditSortResolver.resolve("actor_id,DESC");

        // THEN
        assertThat(sort.getOrderFor("updatedBy")).isNotNull();
        assertThat(sort.getOrderFor("updatedBy").getDirection()).isEqualTo(Sort.Direction.DESC);
    }

    @Test
    @DisplayName("The query accepts the three fields and rejects any other, with or without direction")
    void query_sortValues_areValidatedByThePattern() {
        // GIVEN / WHEN / THEN
        assertThat(violationsOfSort("occurred_at")).isEmpty();
        assertThat(violationsOfSort("entity_key,asc")).isEmpty();
        assertThat(violationsOfSort("actor_id,desc")).isEmpty();
        // The resolver reads any case, so the query must let it through (a client may send DESC)
        assertThat(violationsOfSort("ENTITY_KEY,DESC")).isEmpty();
        assertThat(violationsOfSort("summary_label")).isNotEmpty();
        assertThat(violationsOfSort("entity_key,up")).isNotEmpty();
        assertThat(violationsOfSort("entity_key,asc,desc")).isNotEmpty();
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
