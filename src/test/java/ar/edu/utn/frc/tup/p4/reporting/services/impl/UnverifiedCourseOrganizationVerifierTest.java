package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.TestOrganizations;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * The verifier of the mode off: it accepts every course and calls nobody.
 * It has no collaborator, so it cannot reach course-service.
 */
@Tag("unit")
@DisplayName("UnverifiedCourseOrganizationVerifier")
class UnverifiedCourseOrganizationVerifierTest {

    @Test
    @DisplayName("Every course is accepted without any lookup")
    void requireAllInOrganization_anyCourse_isAccepted() {
        // GIVEN
        UnverifiedCourseOrganizationVerifier verifier = new UnverifiedCourseOrganizationVerifier();

        // WHEN / THEN
        assertDoesNotThrow(() -> verifier.requireAllInOrganization(
                List.of("not-checked", "40000000-0000-4000-8000-000000000004"), TestOrganizations.ORGANIZATION_ID));
    }
}