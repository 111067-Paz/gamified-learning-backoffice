package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.repositories.OrganizationStatusRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Covers which requests attest an organization, the in-memory cache and the tolerance to data failures. */
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for OrganizationAttestationServiceImpl")
class OrganizationAttestationServiceImplTest {

    @Mock
    private OrganizationStatusRepository organizationStatusRepository;

    @InjectMocks
    private OrganizationAttestationServiceImpl service;

    @Test
    @DisplayName("A person with a valid organization UUID registers that organization once")
    void attest_personWithValidUuid_registersOrganization() {
        // GIVEN
        UUID organizationId = UUID.randomUUID();

        // WHEN
        service.attest("user", organizationId.toString());

        // THEN
        verify(organizationStatusRepository, times(1)).registerIfAbsent(organizationId);
    }

    @Test
    @DisplayName("The same organization is sent to the repository only once")
    void attest_sameOrganizationTwice_registersOnlyOnce() {
        // GIVEN
        UUID organizationId = UUID.randomUUID();

        // WHEN
        service.attest("user", organizationId.toString());
        service.attest("user", organizationId.toString());

        // THEN
        verify(organizationStatusRepository, times(1)).registerIfAbsent(organizationId);
    }

    @Test
    @DisplayName("Two different organizations are registered once each")
    void attest_twoOrganizations_registersEach() {
        // GIVEN
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        // WHEN
        service.attest("user", first.toString());
        service.attest("user", second.toString());

        // THEN
        verify(organizationStatusRepository, times(1)).registerIfAbsent(first);
        verify(organizationStatusRepository, times(1)).registerIfAbsent(second);
    }

    @Test
    @DisplayName("A service principal never attests an organization")
    void attest_servicePrincipal_ignores() {
        // GIVEN / WHEN
        service.attest("service", UUID.randomUUID().toString());

        // THEN
        verifyNoInteractions(organizationStatusRepository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("A missing or blank principal type is ignored")
    void attest_nullOrBlankPrincipal_ignores(String principalType) {
        // GIVEN / WHEN
        service.attest(principalType, UUID.randomUUID().toString());

        // THEN
        verifyNoInteractions(organizationStatusRepository);
    }

    @Test
    @DisplayName("An unknown principal type is ignored")
    void attest_unknownPrincipalType_ignores() {
        // GIVEN / WHEN
        service.attest("robot", UUID.randomUUID().toString());

        // THEN
        verifyNoInteractions(organizationStatusRepository);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("A missing or blank organization header is ignored")
    void attest_nullOrBlankHeader_ignores(String organizationHeader) {
        // GIVEN / WHEN
        service.attest("user", organizationHeader);

        // THEN
        verifyNoInteractions(organizationStatusRepository);
    }

    @Test
    @DisplayName("An invalid UUID is ignored without propagating an exception")
    void attest_invalidUuid_ignoresWithoutException() {
        // GIVEN / WHEN / THEN
        assertDoesNotThrow(() -> service.attest("user", "not-a-uuid"));
        verifyNoInteractions(organizationStatusRepository);
    }

    @Test
    @DisplayName("The principal type is matched ignoring case")
    void attest_uppercasePrincipalType_registers() {
        // GIVEN
        UUID organizationId = UUID.randomUUID();

        // WHEN
        service.attest("USER", organizationId.toString());

        // THEN
        verify(organizationStatusRepository).registerIfAbsent(organizationId);
    }

    @Test
    @DisplayName("Surrounding whitespace in the organization header is trimmed")
    void attest_headerWithSurroundingSpaces_registersTrimmedUuid() {
        // GIVEN
        UUID organizationId = UUID.randomUUID();

        // WHEN
        service.attest("user", "  " + organizationId + " ");

        // THEN
        verify(organizationStatusRepository).registerIfAbsent(organizationId);
    }

    @Test
    @DisplayName("A data access failure is swallowed")
    void attest_repositoryThrowsDataAccessException_swallowsIt() {
        // GIVEN
        UUID organizationId = UUID.randomUUID();
        doThrow(new DataAccessResourceFailureException("database down"))
                .when(organizationStatusRepository).registerIfAbsent(organizationId);

        // WHEN / THEN
        assertDoesNotThrow(() -> service.attest("user", organizationId.toString()));
        verify(organizationStatusRepository).registerIfAbsent(organizationId);
    }

    @Test
    @DisplayName("After a failure the organization is not cached, so the next call retries")
    void attest_afterRepositoryFailure_retriesNextCall() {
        // GIVEN
        UUID organizationId = UUID.randomUUID();
        doThrow(new DataAccessResourceFailureException("database down"))
                .doNothing()
                .when(organizationStatusRepository).registerIfAbsent(organizationId);
        service.attest("user", organizationId.toString());

        // WHEN
        service.attest("user", organizationId.toString());
        service.attest("user", organizationId.toString());

        // THEN
        verify(organizationStatusRepository, times(2)).registerIfAbsent(organizationId);
    }
}
