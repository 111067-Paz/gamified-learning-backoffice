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
import org.junit.jupiter.api.function.Executable;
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
 * Security tests verifying @PreAuthorize(SecurityExpressions.ADMIN_OR_PROFESSOR) on ReportExportController.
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
    @DisplayName("ADMIN role is authorized to request report exports")
    void requestExport_admin_isAllowed() {
        // GIVEN
        authenticateAs("ADMIN");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.DYNAMIC_METRICS)
                .build();
        when(reportExportService.requestExport(any())).thenReturn(ExportJobResponseDto.builder().jobId(UUID.randomUUID()).build());

        // WHEN
        ResponseEntity<ExportJobResponseDto> response = controller.requestExport(request);

        // THEN
        assertNotNull(response);
        verify(reportExportService).requestExport(any());
    }

    @Test
    @DisplayName("PROFESSOR role is authorized to request report exports for courses")
    void requestExport_professor_isAllowed() {
        // GIVEN
        authenticateAs("PROFESSOR");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.COHORT_SUMMARY)
                .courseId("CS-101")
                .build();
        when(reportExportService.requestExport(any())).thenReturn(ExportJobResponseDto.builder().jobId(UUID.randomUUID()).build());

        // WHEN
        ResponseEntity<ExportJobResponseDto> response = controller.requestExport(request);

        // THEN
        assertNotNull(response);
        verify(reportExportService).requestExport(any());
    }

    @Test
    @DisplayName("STUDENT role is rejected with 403 AccessDeniedException")
    void requestExport_student_isDenied() {
        // GIVEN
        authenticateAs("STUDENT");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.DYNAMIC_METRICS)
                .build();

        // WHEN
        Executable action = () -> controller.requestExport(request);

        // THEN
        assertThrows(AccessDeniedException.class, action);
        verifyNoInteractions(reportExportService);
    }

    @Test
    @DisplayName("Anonymous unauthenticated caller is rejected")
    void requestExport_anonymous_isDenied() {
        // GIVEN
        SecurityContextHolder.clearContext();
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.DYNAMIC_METRICS)
                .build();

        // WHEN
        Executable action = () -> controller.requestExport(request);

        // THEN
        assertThrows(Exception.class, action);
        verifyNoInteractions(reportExportService);
    }

    @Test
    @DisplayName("PROFESSOR role is authorized to download report exports")
    void downloadExport_professor_isAllowed() {
        // GIVEN
        authenticateAs("PROFESSOR");
        UUID jobId = UUID.randomUUID();
        when(reportExportService.downloadExport(jobId)).thenReturn(
                ExportDownloadDto.builder().fileName("test.csv").contentType("text/csv").content(new byte[0]).build()
        );

        // WHEN
        ResponseEntity<byte[]> response = controller.downloadExport(jobId);

        // THEN
        assertNotNull(response);
        verify(reportExportService).downloadExport(jobId);
    }
}
