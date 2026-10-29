package ar.edu.utn.frc.tup.p4.administration.services;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("AuditHistoryFilter")
class AuditHistoryFilterTest {

    private static final Instant FROM = Instant.parse("2026-10-15T03:00:00Z");
    private static final Instant TO = Instant.parse("2026-10-23T02:59:00Z");

    @Test
    @DisplayName("of trims the text and the event types, and drops blanks and repeats")
    void of_rawValues_areNormalized() {
        // GIVEN / WHEN
        AuditHistoryFilter filter = AuditHistoryFilter.of("  PAR-13 ", " usr-1 ",
                Arrays.asList(" PARAMETER_CHANGED", "", null, "PARAMETER_CHANGED "), FROM, TO);

        // THEN
        assertThat(filter.resource()).isEqualTo("PAR-13");
        assertThat(filter.actorId()).isEqualTo("usr-1");
        assertThat(filter.eventTypes()).containsExactly("PARAMETER_CHANGED");
        assertThat(filter.from()).isEqualTo(FROM);
        assertThat(filter.to()).isEqualTo(TO);
    }

    @Test
    @DisplayName("of with blank text and no event types is the same as no filter")
    void of_blankValues_equalsNone() {
        // GIVEN / WHEN
        AuditHistoryFilter filter = AuditHistoryFilter.of("  ", "", null, null, null);

        // THEN
        assertThat(filter).isEqualTo(AuditHistoryFilter.NONE);
        assertThat(filter.resource()).isNull();
        assertThat(filter.actorId()).isNull();
        assertThat(filter.eventTypes()).isEmpty();
    }

    @Test
    @DisplayName("Without event types it asks for changes and creations")
    void noEventTypes_asksForEverything() {
        // GIVEN / WHEN
        AuditHistoryFilter filter = AuditHistoryFilter.NONE;

        // THEN
        assertThat(filter.asksForChanges()).isTrue();
        assertThat(filter.asksForCreations()).isTrue();
        assertThat(filter.canMatch()).isTrue();
    }

    @Test
    @DisplayName("Only PARAMETER_CHANGED asks for the changes and not the creations")
    void onlyChanges_asksForChangesOnly() {
        // GIVEN / WHEN
        AuditHistoryFilter filter = AuditHistoryFilter.of(null, null, List.of("PARAMETER_CHANGED"), null, null);

        // THEN
        assertThat(filter.asksForChanges()).isTrue();
        assertThat(filter.asksForCreations()).isFalse();
        assertThat(filter.canMatch()).isTrue();
    }

    @Test
    @DisplayName("Only PARAMETER_DEFINITION_CREATED asks for the creations and not the changes")
    void onlyCreations_asksForCreationsOnly() {
        // GIVEN / WHEN
        AuditHistoryFilter filter = AuditHistoryFilter.of(null, null,
                List.of("PARAMETER_DEFINITION_CREATED"), null, null);

        // THEN
        assertThat(filter.asksForChanges()).isFalse();
        assertThat(filter.asksForCreations()).isTrue();
    }

    @Test
    @DisplayName("A theme with unknown types keeps the ones the history holds, as GET /audit does")
    void themeWithUnknownTypes_keepsTheKnownOnes() {
        // GIVEN the parameters theme of the screen, which also sends PARAMETER_CONFIRMED
        AuditHistoryFilter filter = AuditHistoryFilter.of(null, null,
                List.of("PARAMETER_CHANGED", "PARAMETER_CONFIRMED", "PARAMETER_DEFINITION_CREATED"), null, null);

        // WHEN / THEN
        assertThat(filter.asksForChanges()).isTrue();
        assertThat(filter.asksForCreations()).isTrue();
    }

    @Test
    @DisplayName("Only event types the history does not hold can match nothing")
    void onlyForeignTypes_canMatchNothing() {
        // GIVEN / WHEN
        AuditHistoryFilter filter = AuditHistoryFilter.of(null, null,
                List.of("ADMIN_ASSIGNED", "CREDENTIAL_CREATED"), null, null);

        // THEN
        assertThat(filter.canMatch()).isFalse();
    }

    @Test
    @DisplayName("The event types of a filter cannot be changed after it is built")
    void eventTypes_areUnmodifiable() {
        // GIVEN
        List<String> types = new ArrayList<>(List.of("PARAMETER_CHANGED"));
        AuditHistoryFilter filter = AuditHistoryFilter.of(null, null, types, null, null);

        // WHEN the original list changes
        types.add("PARAMETER_DEFINITION_CREATED");

        // THEN the filter keeps what it was built with, and its set refuses changes
        assertThat(filter.eventTypes()).containsExactly("PARAMETER_CHANGED");
        assertThatThrownBy(() -> filter.eventTypes().add("X")).isInstanceOf(UnsupportedOperationException.class);
    }
}
