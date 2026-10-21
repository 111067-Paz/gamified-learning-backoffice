package ar.edu.utn.frc.tup.p4.reporting.controllers;

import ar.edu.utn.frc.tup.p4.controllers.GlobalExceptionHandler;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportDownloadDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportJobResponseDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportFormat;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportType;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportExportService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class ReportExportControllerTest {

    private static final String BASE_URL = "/api/backoffice/reports/exports";

    @Mock
    private ReportExportService reportExportService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new ReportExportController(reportExportService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("POST /api/backoffice/reports/exports creates pending job and returns 202 ACCEPTED with Location header")
    void requestExport_validPayload_returns202() throws Exception {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        ExportRequestDto request = ExportRequestDto.builder()
                .exportType(ExportType.COHORT_SUMMARY)
                .format(ExportFormat.CSV)
                .courseId("CS-101")
                .build();

        ExportJobResponseDto responseDto = ExportJobResponseDto.builder()
                .jobId(jobId)
                .status(ExportStatus.PENDING)
                .exportType(ExportType.COHORT_SUMMARY)
                .format(ExportFormat.CSV)
                .courseId("CS-101")
                .downloadUrl("/api/backoffice/reports/exports/" + jobId + "/download")
                .expiresAt(OffsetDateTime.now(ZoneOffset.UTC).plusHours(24))
                .build();

        when(reportExportService.requestExport(any(ExportRequestDto.class))).thenReturn(responseDto);

        // WHEN
        ResultActions result = mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));

        // THEN
        result.andExpect(status().isAccepted())
                .andExpect(header().string(HttpHeaders.LOCATION, "/api/backoffice/reports/exports/" + jobId))
                .andExpect(jsonPath("$.job_id").value(jobId.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.export_type").value("COHORT_SUMMARY"))
                .andExpect(jsonPath("$.course_id").value("CS-101"));

        verify(reportExportService).requestExport(any(ExportRequestDto.class));
    }

    @Test
    @DisplayName("POST /api/backoffice/reports/exports with missing exportType returns 400")
    void requestExport_missingExportType_returns400() throws Exception {
        // GIVEN
        ExportRequestDto invalidRequest = ExportRequestDto.builder().build();

        // WHEN
        ResultActions result = mockMvc.perform(post(BASE_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(invalidRequest)));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("export_type"))
                .andExpect(jsonPath("$.errors[0].code").value("VALIDATION_REQUIRED"))
                .andExpect(jsonPath("$.errors[0].params").isMap());
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id} with a non-UUID id returns a structured field error")
    void getExportJob_invalidUuid_returns400WithFieldError() throws Exception {
        // GIVEN
        String invalidId = "not-a-uuid";

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/" + invalidId));

        // THEN
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_INVALID_FORMAT"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("id"))
                .andExpect(jsonPath("$.errors[0].code").value("VALIDATION_INVALID_FORMAT"))
                .andExpect(jsonPath("$.errors[0].params").isMap());
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id} returns job metadata with 200 OK")
    void getExportJob_exists_returns200() throws Exception {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        ExportJobResponseDto responseDto = ExportJobResponseDto.builder()
                .jobId(jobId)
                .status(ExportStatus.COMPLETED)
                .exportType(ExportType.TEACHER_PANEL)
                .build();

        when(reportExportService.getExportJob(jobId)).thenReturn(responseDto);

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/{id}", jobId));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.job_id").value(jobId.toString()))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.export_type").value("TEACHER_PANEL"));

        verify(reportExportService).getExportJob(jobId);
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id} when not found returns 404")
    void getExportJob_notFound_returns404() throws Exception {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        when(reportExportService.getExportJob(jobId))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "Not found"));

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/{id}", jobId));

        // THEN
        result.andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id}/download returns CSV attachment with 200 OK")
    void downloadExport_valid_returnsCsv() throws Exception {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        byte[] csvBytes = "studentId,courseId\r\nstd-1,CS-101\r\n".getBytes(StandardCharsets.UTF_8);
        ExportDownloadDto downloadDto = ExportDownloadDto.builder()
                .fileName("test.csv")
                .contentType("text/csv; charset=UTF-8")
                .content(csvBytes)
                .build();

        when(reportExportService.downloadExport(jobId)).thenReturn(downloadDto);

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/{id}/download", jobId));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"test.csv\""))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8"))
                .andExpect(content().bytes(csvBytes));

        verify(reportExportService).downloadExport(jobId);
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id}/download sanitizes the file name in the header")
    void downloadExport_unsafeFileName_isSanitizedInTheHeader() throws Exception {
        // GIVEN: a stored name with a quote, a line break and a space
        UUID jobId = UUID.randomUUID();
        ExportDownloadDto downloadDto = ExportDownloadDto.builder()
                .fileName("evil\"\r\nX: y.csv")
                .contentType("text/csv; charset=UTF-8")
                .content(new byte[0])
                .build();
        when(reportExportService.downloadExport(jobId)).thenReturn(downloadDto);

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/{id}/download", jobId));

        // THEN
        result.andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"evil___X__y.csv\""));
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id}/download when expired returns 410 GONE")
    void downloadExport_expired_returns410() throws Exception {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        when(reportExportService.downloadExport(jobId))
                .thenThrow(new ResponseStatusException(HttpStatus.GONE, "Expired"));

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/{id}/download", jobId));

        // THEN
        result.andExpect(status().isGone());
    }

    @Test
    @DisplayName("GET /api/backoffice/reports/exports/{id}/download when access denied returns 403")
    void downloadExport_accessDenied_returns403() throws Exception {
        // GIVEN
        UUID jobId = UUID.randomUUID();
        when(reportExportService.downloadExport(jobId))
                .thenThrow(new AccessDeniedException("Access denied"));

        // WHEN
        ResultActions result = mockMvc.perform(get(BASE_URL + "/{id}/download", jobId));

        // THEN
        result.andExpect(status().isForbidden());
    }
}
