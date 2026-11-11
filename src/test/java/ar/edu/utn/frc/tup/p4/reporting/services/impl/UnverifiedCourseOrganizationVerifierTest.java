package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.CourseSummaryItemDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The verifier of the mode off: it accepts every course as sent and calls
 * nobody. It has no collaborator, so it cannot reach course-service.
 */
@Tag("unit")
@DisplayName("UnverifiedCourseOrganizationVerifier")
class UnverifiedCourseOrganizationVerifierTest {

    @Test
    @DisplayName("Every course is accepted as sent, once per id, without any lookup")
    void requireAllInOrganization_anyCourse_isReturnedAsSent() {
        // GIVEN
        UnverifiedCourseOrganizationVerifier verifier = new UnverifiedCourseOrganizationVerifier();
        CourseSummaryItemDto notChecked = CourseSummaryItemDto.builder().id("not-checked").name("A").build();
        CourseSummaryItemDto course = CourseSummaryItemDto.builder()
                .id("40000000-0000-4000-8000-000000000004").name("B").build();

        // WHEN
        List<CourseSummaryItemDto> accepted = verifier.requireAllInOrganization(
                List.of(notChecked, course, notChecked), TestOrganizations.ORGANIZATION_ID);

        // THEN
        assertThat(accepted).containsExactly(notChecked, course);
    }
}
