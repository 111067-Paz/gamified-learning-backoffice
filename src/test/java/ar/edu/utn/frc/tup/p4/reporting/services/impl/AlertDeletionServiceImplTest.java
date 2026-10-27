package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.exceptions.ResourceNotFoundException;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.reporting.repositories.AlertRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Scope, validation and atomic logical deletion without loading alert history. */
@ExtendWith(MockitoExtension.class)
class AlertDeletionServiceImplTest {

    @Mock
    private AlertRepository repository;
    @Mock
    private ReportScopeResolver scope;
    @InjectMocks
    private AlertDeletionServiceImpl service;

    @Test
    void deleteAlert_nullId_rejectsInput() {
        // GIVEN / WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.deleteAlert(null));
        verify(repository, never()).markDeleted(any(), any());
    }

    @Test
    void deleteAlert_missingAlert_reportsNotFound() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        // WHEN / THEN
        final ResourceNotFoundException error = assertThrows(ResourceNotFoundException.class,
                () -> service.deleteAlert(id));
        assertEquals(BackofficeErrorCode.BACKOFFICE_ALERT_NOT_FOUND, error.getErrorCode());
        assertEquals(String.valueOf(id), error.getParams().get("alert_id"));
        verify(scope).resolve(null);
        verify(repository).markDeleted(eq(id), any(OffsetDateTime.class));
    }

    @Test
    void deleteAlert_existingAlert_marksDeletedWithoutPhysicalRemoval() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        when(repository.markDeleted(eq(id), any(OffsetDateTime.class))).thenReturn(1);
        // WHEN
        service.deleteAlert(id);
        // THEN
        verify(scope).resolve(null);
        verify(repository).markDeleted(eq(id), any(OffsetDateTime.class));
        verify(repository, never()).deleteById(any());
    }

    @Test
    void deleteAlert_deniedScope_neverWrites() {
        // GIVEN
        final UUID id = UUID.randomUUID();
        when(scope.resolve(null)).thenThrow(new AccessDeniedException("Administrator scope required"));
        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> service.deleteAlert(id));
        verify(repository, never()).markDeleted(any(), any());
    }
}
