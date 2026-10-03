package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.StudentActivitySummaryDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.entities.RiskLevel;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.CohortSummaryQuery;
import ar.edu.utn.frc.tup.p4.reporting.services.CsvStreamGenerator;
import ar.edu.utn.frc.tup.p4.reporting.services.access.ReportScopeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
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
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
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
    private CsvStreamGenerator csvStreamGenerator;

    @Mock
    private CohortSummaryQuery cohortSummaryQuery;

    @Mock
    private DomainEventOutbox domainEventOutbox;

    @Mock
    private ReportScopeResolver reportScopeResolver;

    private ReportExportServiceImpl reportExportService;

    @BeforeEach
    void setUp() {
        ReportDatasetFormatter datasetFormatter = new ReportDatasetFormatter(cohortSummaryQuery);
        reportExportService = new ReportExportServiceImpl(
                exportJobRepository,
                csvStreamGenerator,
                datasetFormatter,
                domainEventOutbox,
                Optional.of(reportScopeResolver)
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("requestExport as ADMIN with platform scope creates job, generates CSV and emits EXPORT_READY outbox event")
    void requestExport_adminPlatformScope_success() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.DYNAMIC_METRICS)
                .format(ExportFormat.CSV)
                .build();

        byte[] fakeCsv = "metric,value\r\n".getBytes(StandardCharsets.UTF_8);
        when(csvStreamGenerator.generateCsvBytes(anyList(), anyList())).thenReturn(fakeCsv);
        when(exportJobRepository.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ExportJobResponseDto response = reportExportService.requestExport(request);

        // THEN
        assertNotNull(response);
        assertEquals(ExportStatus.COMPLETED, response.getStatus());
        assertEquals(ExportType.DYNAMIC_METRICS, response.getExportType());

        ArgumentCaptor<OutboxEventRequestDto> outboxCaptor = ArgumentCaptor.forClass(OutboxEventRequestDto.class);
        verify(domainEventOutbox).append(outboxCaptor.capture());

        OutboxEventRequestDto captured = outboxCaptor.getValue();
        assertEquals("ReportExport", captured.getAggregateType());
        assertEquals("EXPORT_READY", captured.getEventType());
        assertEquals("notifications.events", captured.getTopic());
    }

    @Test
    @DisplayName("requestExport as PROFESSOR for assigned course queries cohort summaries, generates CSV and sets course partition key")
    void requestExport_professorCourseScope_success() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.COHORT_SUMMARY)
                .courseId(COURSE_ID)
                .build();

        StudentActivitySummaryDto student = StudentActivitySummaryDto.builder()
                .studentId("std-1")
                .courseId(COURSE_ID)
                .attempts(5)
                .passed(4)
                .failed(1)
                .riskLevel(RiskLevel.GREEN)
                .build();

        when(cohortSummaryQuery.getCohortSummary(COURSE_ID)).thenReturn(List.of(student));
        byte[] fakeCsv = "studentId,courseId\r\nstd-1,CS-101\r\n".getBytes(StandardCharsets.UTF_8);
        when(csvStreamGenerator.generateCsvBytes(anyList(), anyList())).thenReturn(fakeCsv);
        when(exportJobRepository.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ExportJobResponseDto response = reportExportService.requestExport(request);

        // THEN
        assertNotNull(response);
        assertEquals(ExportStatus.COMPLETED, response.getStatus());
        assertEquals(COURSE_ID, response.getCourseId());

        verify(reportScopeResolver).resolve(COURSE_ID);
        ArgumentCaptor<OutboxEventRequestDto> outboxCaptor = ArgumentCaptor.forClass(OutboxEventRequestDto.class);
        verify(domainEventOutbox).append(outboxCaptor.capture());
        assertEquals(COURSE_ID, outboxCaptor.getValue().getPartitionKey());
    }

    @Test
    @DisplayName("requestExport throws IllegalArgumentException when request or exportType is null")
    void requestExport_invalidInputs_throwsIllegalArgumentException() {
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        assertThrows(IllegalArgumentException.class, () -> reportExportService.requestExport(null));
        assertThrows(IllegalArgumentException.class, () -> reportExportService.requestExport(new ExportRequestDto()));
    }

    @Test
    @DisplayName("requestExport handles generation error by marking job FAILED and skipping outbox emission")
    void requestExport_generationFailure_marksFailed() {
        // GIVEN
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.DYNAMIC_METRICS)
                .build();

        when(csvStreamGenerator.generateCsvBytes(anyList(), anyList())).thenThrow(new RuntimeException("CSV error"));
        when(exportJobRepository.save(any(ExportJob.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ExportJobResponseDto response = reportExportService.requestExport(request);

        // THEN
        assertNotNull(response);
        assertEquals(ExportStatus.FAILED, response.getStatus());
        assertEquals("CSV error", response.getErrorMessage());
        verify(domainEventOutbox, never()).append(any());
    }

    @Test
    @DisplayName("getExportJob allows access to requester and returns job details")
    void getExportJob_ownerAccess_success() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.COMPLETED, 24);
        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN
        ExportJobResponseDto response = reportExportService.getExportJob(jobId);

        // THEN
        assertNotNull(response);
        assertEquals(jobId, response.getJobId());
        assertEquals(ExportStatus.COMPLETED, response.getStatus());
    }

    @Test
    @DisplayName("getExportJob throws AccessDeniedException when another non-admin user accesses the job")
    void getExportJob_foreignUserAccess_throwsAccessDenied() {
        // GIVEN
        setAuth("other-prof", "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.COMPLETED, 24);
        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN / THEN
        assertThrows(AccessDeniedException.class, () -> reportExportService.getExportJob(jobId));
    }

    @Test
    @DisplayName("getExportJob throws 404 NOT_FOUND when job does not exist")
    void getExportJob_notFound_throwsNotFound() {
        setAuth(USER_ADMIN, "ROLE_ADMIN");
        UUID jobId = UUID.randomUUID();
        when(exportJobRepository.findById(jobId)).thenReturn(Optional.empty());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> reportExportService.getExportJob(jobId));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    @DisplayName("downloadExport returns file content when completed and not expired")
    void downloadExport_success() {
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
    @DisplayName("downloadExport throws 410 GONE when download link has expired")
    void downloadExport_expired_throwsGone() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.COMPLETED, -1);
        job.setFileContent("dummy".getBytes(StandardCharsets.UTF_8));

        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN / THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> reportExportService.downloadExport(jobId));
        assertEquals(HttpStatus.GONE, ex.getStatusCode());
        assertEquals(ExportStatus.EXPIRED, job.getStatus());
        verify(exportJobRepository).save(job);
    }

    @Test
    @DisplayName("downloadExport throws 400 BAD_REQUEST when job is not COMPLETED")
    void downloadExport_pendingJob_throwsBadRequest() {
        // GIVEN
        setAuth(USER_PROF, "ROLE_PROFESSOR");
        UUID jobId = UUID.randomUUID();
        ExportJob job = createMockJob(jobId, USER_PROF, ExportStatus.PENDING, 24);

        when(exportJobRepository.findById(jobId)).thenReturn(Optional.of(job));

        // WHEN / THEN
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> reportExportService.downloadExport(jobId));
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
}
