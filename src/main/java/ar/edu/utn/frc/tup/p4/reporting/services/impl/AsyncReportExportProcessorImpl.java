package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReadyEventPayload;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AsyncReportExportProcessor;
import ar.edu.utn.frc.tup.p4.reporting.services.CsvStreamGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Asynchronous worker executing report export jobs in the background.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AsyncReportExportProcessorImpl implements AsyncReportExportProcessor {

    /** Default Kafka topic for outbox notifications. */
    public static final String DEFAULT_NOTIFICATIONS_TOPIC = "notifications.events";

    /** DateTime formatter for file naming timestamps. */
    private static final DateTimeFormatter FILE_TS_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    /** Repository for managing export job entities. */
    private final ExportJobRepository exportJobRepository;

    /** Generator for RFC 4180 compliant CSV buffers. */
    private final CsvStreamGenerator csvStreamGenerator;

    /** Helper formatter for report datasets into tabular rows. */
    private final ReportDatasetFormatter datasetFormatter;

    /** Transactional outbox writer for platform domain events. */
    private final DomainEventOutbox domainEventOutbox;

    /** Destination topic name for notifications. */
    @Value("${app.notifications.topic:" + DEFAULT_NOTIFICATIONS_TOPIC + "}")
    private String notificationsTopic = DEFAULT_NOTIFICATIONS_TOPIC;

    /**
     * {@inheritDoc}
     */
    @Override
    @Async("exportTaskExecutor")
    @Transactional
    public void processExportAsync(final UUID jobId) {
        final Optional<ExportJob> optionalJob = exportJobRepository.findById(jobId);
        if (optionalJob.isEmpty()) {
            log.warn("Export job {} not found for background execution", jobId);
            return;
        }

        final ExportJob job = optionalJob.get();
        job.setStatus(ExportStatus.PROCESSING);
        exportJobRepository.save(job);

        try {
            final String timestamp = OffsetDateTime.now(ZoneOffset.UTC).format(FILE_TS_FORMATTER);
            final List<String> headers = datasetFormatter.getHeaders(job.getExportType());
            final List<List<String>> rows = datasetFormatter.getRows(job.getExportType(), job.getCourseId(), timestamp);

            final byte[] csvBytes = csvStreamGenerator.generateCsvBytes(headers, rows);
            final String coursePrefix = job.getCourseId() != null ? job.getCourseId() + "_" : "";
            final String typeName = job.getExportType().name().toLowerCase(Locale.ROOT);
            final String fileName = "export_" + typeName + "_" + coursePrefix + timestamp + ".csv";

            job.setFileContent(csvBytes);
            job.setFileName(fileName);
            job.setStatus(ExportStatus.COMPLETED);
            job.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            exportJobRepository.save(job);

            publishExportReadyEvent(job);
        } catch (Exception ex) {
            log.error("Failed to execute background export job {}", jobId, ex);
            job.setStatus(ExportStatus.FAILED);
            job.setErrorMessage(ex.getMessage());
            job.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            exportJobRepository.save(job);
        }
    }

    private void publishExportReadyEvent(final ExportJob job) {
        final ExportReadyEventPayload payload = ExportReadyEventPayload.builder()
                .exportId(job.getId())
                .requesterId(job.getRequesterId())
                .courseId(job.getCourseId())
                .format(job.getFormat().name())
                .downloadUrl(job.getDownloadUrl())
                .expiresAt(job.getExpiresAt())
                .build();

        final String topic = StringUtils.hasText(notificationsTopic) ? notificationsTopic : DEFAULT_NOTIFICATIONS_TOPIC;
        final String partitionKey = job.getCourseId() != null ? job.getCourseId() : job.getId().toString();

        domainEventOutbox.append(OutboxEventRequestDto.builder()
                .aggregateType("ReportExport")
                .aggregateId(job.getId().toString())
                .partitionKey(partitionKey)
                .eventType("EXPORT_READY")
                .payload(payload)
                .topic(topic)
                .build());

        log.info("Published EXPORT_READY outbox event for exportId {}", job.getId());
    }
}
