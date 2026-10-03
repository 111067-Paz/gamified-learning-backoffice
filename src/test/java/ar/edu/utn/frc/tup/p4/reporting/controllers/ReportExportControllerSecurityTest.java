package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportExportService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests that ReportExportController enforces @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR),
 * allowing ADMIN and PROFESSOR while rejecting unauthorized roles or unauthenticated requests.
 */
@Tag("security")
@Tag("unit")
@SpringJUnitConfig(ReportExportControllerSecurityTest.TestConfig.class)
class ReportExportControllerSecurityTest {

    @Configuration
    @EnableMethodSecurity
    static class TestConfig {

        @Bean
        ReportExportService reportExportService() {
            return Mockito.mock(ReportExportService.class);
        }

        @Bean
        ReportExportController reportExportController(ReportExportService reportExportService) {
            return new ReportExportController(reportExportService);
        }
    }

    @Autowired
    private ReportExportController controller;

    @Autowired
    private ReportExportService reportExportService;

    @BeforeEach
    void resetMocks() {
        Mockito.reset(reportExportService);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(String role) {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        "user-1", null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    @Test
    @DisplayName("ADMIN puede solicitar exportación y descargar")
    void requestExport_admin_allowed() {
        authenticateAs("ADMIN");
        ExportRequestDto request = ExportRequestDto.builder().exportType(ExportType.DYNAMIC_METRICS).build();
        when(reportExportService.requestExport(any())).thenReturn(ExportJobResponseDto.builder().build());

        ResponseEntity<ExportJobResponseDto> response = controller.requestExport(request);

        assertNotNull(response);
        verify(reportExportService).requestExport(any());
    }

    @Test
    @DisplayName("PROFESSOR puede solicitar exportación")
    void requestExport_professor_allowed() {
        authenticateAs("PROFESSOR");
        ExportRequestDto request = ExportRequestDto.builder().exportType(ExportType.COHORT_SUMMARY).courseId("CS-101").build();
        when(reportExportService.requestExport(any())).thenReturn(ExportJobResponseDto.builder().build());

        ResponseEntity<ExportJobResponseDto> response = controller.requestExport(request);

        assertNotNull(response);
        verify(reportExportService).requestExport(any());
    }

    @Test
    @DisplayName("STUDENT es rechazado con 403 AccessDeniedException")
    void requestExport_student_denied() {
        authenticateAs("STUDENT");
        ExportRequestDto request = ExportRequestDto.builder().exportType(ExportType.DYNAMIC_METRICS).build();

        assertThrows(AccessDeniedException.class, () -> controller.requestExport(request));
        verifyNoInteractions(reportExportService);
    }

    @Test
    @DisplayName("Usuario anónimo es rechazado")
    void requestExport_anonymous_denied() {
        SecurityContextHolder.clearContext();
        ExportRequestDto request = ExportRequestDto.builder().exportType(ExportType.DYNAMIC_METRICS).build();

        assertThrows(Exception.class, () -> controller.requestExport(request));
        verifyNoInteractions(reportExportService);
    }

    @Test
    @DisplayName("PROFESSOR puede descargar exportación")
    void downloadExport_professor_allowed() {
        authenticateAs("PROFESSOR");
        UUID jobId = UUID.randomUUID();
        when(reportExportService.downloadExport(jobId)).thenReturn(
                ExportDownloadDto.builder().fileName("test.csv").contentType("text/csv").content(new byte[0]).build()
        );

        ResponseEntity<byte[]> response = controller.downloadExport(jobId);

        assertNotNull(response);
        verify(reportExportService).downloadExport(jobId);
    }
}
