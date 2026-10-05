package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobSummaryProjection;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AsyncReportExportProcessor;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
class ReportExportServiceImplTest {

    private static final String COURSE_ID = "CS-101";
    private static final String USER_ADMIN = "admin-1";
    private static final String USER_PROF = "prof-1";

    @Mock
    private ExportJobRepository exportJobRepository;

    @Mock
    private AsyncReportExportProcessor asyncProcessor;

    @Mock
    private ReportScopeResolver reportScopeResolver;

    private ModelMapper modelMapper;
    private ReportExportServiceImpl reportExportService;

    @BeforeEach
    void setUp() {
        modelMapper = new ModelMapper();
        reportExportService = new ReportExportServiceImpl(
                exportJobRepository,
                asyncProcessor,
                Optional.of(reportScopeResolver),
                modelMapper,
                new ExportAccessGuard()
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("requestExport as ADMIN creates pending job and dispatches async execution")
    void requestExport_adminPlatformScope_success() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.DYNAMIC_METRICS)
                .format(ExportFormat.CSV)
                .build();

        when(exportJobRepository.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ExportJobResponseDto response = reportExportService.requestExport(request);

        // THEN
        assertNotNull(response);
        assertEquals(ExportStatus.PENDING, response.getStatus());
        assertEquals(ExportType.DYNAMIC_METRICS, response.getExportType());
        verify(asyncProcessor).processExportAsync(any(UUID.class));
    }

    @Test
    @DisplayName("requestExport as PROFESSOR for assigned course resolves scope and dispatches async job")
    void requestExport_professorCourseScope_success() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.COHORT_SUMMARY)
                .courseId(COURSE_ID)
                .build();

        when(exportJobRepository.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ExportJobResponseDto response = reportExportService.requestExport(request);

        // THEN
        assertNotNull(response);
        assertEquals(ExportStatus.PENDING, response.getStatus());
        assertEquals(COURSE_ID, response.getCourseId());
        verify(reportScopeResolver).resolve(COURSE_ID);
        verify(asyncProcessor).processExportAsync(any(UUID.class));
    }

    @Test
    @DisplayName("requestExport for COHORT_SUMMARY without courseId fails fast with 400 Bad Request")
    void requestExport_cohortSummaryWithoutCourse_throwsBadRequest() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.COHORT_SUMMARY)
                .build();

        // WHEN
        Executable action = () -> reportExportService.requestExport(request);

        // THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("requestExport for TEACHER_PANEL without courseId fails fast with 400 Bad Request")
    void requestExport_teacherPanelWithoutCourse_throwsBadRequest() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.TEACHER_PANEL)
                .build();

        // WHEN
        Executable action = () -> reportExportService.requestExport(request);

        // THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    @DisplayName("requestExport throws IllegalArgumentException when request or exportType is null")
    void requestExport_invalidInputs_throwsIllegalArgumentException() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");

        // WHEN
        Executable nullRequestAction = () -> reportExportService.requestExport(null);
        Executable emptyRequestAction = () -> reportExportService.requestExport(new ExportRequestDto());

        // THEN
        assertThrows(IllegalArgumentException.class, nullRequestAction);
        IllegalArgumentException emptyRequest = assertThrows(IllegalArgumentException.class, emptyRequestAction);
        assertEquals("Export request and export_type must not be null", emptyRequest.getMessage());
    }

    @Test
    @DisplayName("getExportJob allows access to requester and returns projection details without loading blob")
    void getExportJob_ownerAccess_success() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJobSummaryProjection projection = createMockProjection(jobId, USER_PROF, ExportStatus.COMPLETED, 24);
        when(exportJobRepository.findSummaryById(jobId)).thenReturn(Optional.of(projection));

        // WHEN
        ExportJobResponseDto response = reportExportService.getExportJob(jobId);

        // THEN
        assertNotNull(response);
        assertEquals(jobId, response.getJobId());
        assertEquals(ExportStatus.COMPLETED, response.getStatus());
    }

    @Test
    @DisplayName("getExportJob throws AccessDeniedException when non-admin user accesses foreign job")
    void getExportJob_foreignUserAccess_throwsAccessDenied() {
        // GIVEN
        setAuth("other-prof", "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJobSummaryProjection projection = createMockProjection(jobId, USER_PROF, ExportStatus.COMPLETED, 24);
        when(exportJobRepository.findSummaryById(jobId)).thenReturn(Optional.of(projection));

        // WHEN
        Executable action = () -> reportExportService.getExportJob(jobId);

        // THEN
        assertThrows(AccessDeniedException.class, action);
    }

    @Test
    @DisplayName("getExportJob throws 404 NOT_FOUND when job does not exist")
    void getExportJob_notFound_throwsNotFound() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        UUID jobId = UUID.randomUUID();
        when(exportJobRepository.findSummaryById(jobId)).thenReturn(Optional.empty());

        // WHEN
        Executable action = () -> reportExportService.getExportJob(jobId);

        // THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    @DisplayName("downloadExport returns file content when completed and not expired")
    void downloadExport_completedNotExpired_returnsFileContent() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.COMPLETED, 24);
        byte[] expectedContent = "dummy csv".getBytes(StandardCharsets.UTF_8);
        job.setFileContent(expectedContent);
        job.setFileName("test.csv");

        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN
        ExportDownloadDto download = reportExportService.downloadExport(jobId);

        // THEN
        assertNotNull(download);
        assertEquals("test.csv", download.getFileName());
        assertEquals("text/csv; charset=UTF-8", download.getContentType());
        assertArrayEquals(expectedContent, download.getContent());
    }

    @Test
    @DisplayName("downloadExport throws 410 GONE when download link has expired and purges binary content")
    void downloadExport_expired_throwsGoneAndPurgesContent() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.COMPLETED, -1);
        job.setFileContent("dummy".getBytes(StandardCharsets.UTF_8));

        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN
        Executable action = () -> reportExportService.downloadExport(jobId);

        // THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.GONE, ex.getStatusCode());
        verify(exportJobRepository).purgeExpiredJobContent(jobId);
    }

    @Test
    @DisplayName("downloadExport throws 400 BAD_REQUEST when job is not COMPLETED")
    void downloadExport_pendingJob_throwsBadRequest() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.PENDING, 24);

        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN
        Executable action = () -> reportExportService.downloadExport(jobId);

        // THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, action);
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    private void setAuth(String username, String role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, List.of(new SimpleGrantedAuthority(role)))
        );
    }

    private ExportJob createMockJob(UUID jobId, String requesterId, ExportStatus status, int hoursToExpire) {
        ExportJob job = new ExportJob();
        job.setId(jobId);
        job.setRequesterId(requesterId);
        job.setRequesterRole("PROFESSOR");
        job.setExportType(ExportType.COHORT_SUMMARY);
        job.setFormat(ExportFormat.CSV);
        job.setStatus(status);
        job.setCreatedAt(OffsetDateTime.now(ZoneOffset.UTC).minusHours(1));
        job.setExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(hoursToExpire));
        job.setDownloadUrl("/api/backoffice/reports/exports/" + jobId + "/download");
        return job;
    }

    private ExportJobSummaryProjection createMockProjection(UUID jobId, String requesterId, ExportStatus status, int hours) {
        return new ExportJobSummaryProjection() {
            @Override public UUID getId() { return jobId; }
            @Override public String getRequesterId() { return requesterId; }
            @Override public String getRequesterRole() { return "PROFESSOR"; }
            @Override public String getCourseId() { return COURSE_ID; }
            @Override public ExportType getExportType() { return ExportType.COHORT_SUMMARY; }
            @Override public ExportFormat getFormat() { return ExportFormat.CSV; }
            @Override public ExportStatus getStatus() { return status; }
            @Override public String getFileName() { return "test.csv"; }
            @Override public String getErrorMessage() { return null; }
            @Override public String getDownloadUrl() { return "/api/backoffice/reports/exports/" + jobId + "/download"; }
            @Override public OffsetDateTime getExpiresAt() { return OffsetDateTime.now(ZoneOffset.UTC).plusHours(hours); }
            @Override public OffsetDateTime getCreatedAt() { return OffsetDateTime.now(ZoneOffset.UTC).minusHours(1); }
            @Override public OffsetDateTime getCompletedAt() { return OffsetDateTime.now(ZoneOffset.UTC); }
        };
    }
}
