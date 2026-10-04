package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import ar.edu.utn.frc.tup.p4.reporting.dtos.export.ExportReadyEventPayload;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportJob;
import ar.edu.utn.frc.tup.p4.reporting.entities.ExportStatus;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ExportJobRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.AsyncReportExportProcessor;
import ar.edu.utn.frc.tup.p4.reporting.services.CsvStreamGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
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

    /** Platform transaction manager for demarcating short transactions. */
    private final PlatformTransactionManager transactionManager;

    /** Destination topic name for notifications. */
    private final String notificationsTopic;

    /**
     * Constructor injecting all mandatory collaborators.
     *
     * @param exportJobRepository export job repository
     * @param csvStreamGenerator csv generator
     * @param datasetFormatter dataset formatter
     * @param domainEventOutbox outbox writer
     * @param transactionManager platform transaction manager
     * @param notificationsTopic destination topic for notifications
     */
    public AsyncReportExportProcessorImpl(
            final ExportJobRepository exportJobRepository,
            final CsvStreamGenerator csvStreamGenerator,
            final ReportDatasetFormatter datasetFormatter,
            final DomainEventOutbox domainEventOutbox,
            final PlatformTransactionManager transactionManager,
            @Value("${app.notifications.topic:" + DEFAULT_NOTIFICATIONS_TOPIC + "}") final String notificationsTopic) {
        this.exportJobRepository = exportJobRepository;
        this.csvStreamGenerator = csvStreamGenerator;
        this.datasetFormatter = datasetFormatter;
        this.domainEventOutbox = domainEventOutbox;
        this.transactionManager = transactionManager;
        this.notificationsTopic = notificationsTopic;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    @Async("exportTaskExecutor")
    public void processExportAsync(final UUID jobId) {
        final TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // 1. Mark as PROCESSING in a short, isolated transaction
        final ExportJob job = tx.execute(status -> {
            final Optional<ExportJob> optionalJob = exportJobRepository.findById(jobId);
            if (optionalJob.isEmpty()) {
                return null;
            }
            final ExportJob currentJob = optionalJob.get();
            currentJob.setStatus(ExportStatus.PROCESSING);
            return exportJobRepository.save(currentJob);
        });

        if (job == null) {
            log.warn("Export job {} not found for background execution", jobId);
            return;
        }

        try {
            // 2. CPU and I/O intensive CSV formatting completely outside database transactions
            final String timestamp = OffsetDateTime.now(ZoneOffset.UTC).format(FILE_TS_FORMATTER);
            final List<String> headers = datasetFormatter.getHeaders(job.getExportType());
            final List<List<String>> rows = datasetFormatter.getRows(job.getExportType(), job.getCourseId(), timestamp);

            final byte[] csvBytes = csvStreamGenerator.generateCsvBytes(headers, rows);
            final String coursePrefix = job.getCourseId() != null ? job.getCourseId() + "_" : "";
            final String typeName = job.getExportType().name().toLowerCase(Locale.ROOT);
            final String fileName = "export_" + typeName + "_" + coursePrefix + timestamp + ".csv";

            // 3. Atomically persist completed status, binary content, and domain outbox event
            tx.executeWithoutResult(status -> {
                final ExportJob completedJob = exportJobRepository.findById(jobId).orElse(job);
                completedJob.setFileContent(csvBytes);
                completedJob.setFileName(fileName);
                completedJob.setStatus(ExportStatus.COMPLETED);
                completedJob.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
                exportJobRepository.save(completedJob);

                publishExportReadyEvent(completedJob);
            });
        } catch (Exception ex) {
            log.error("Failed to execute background export job {}", jobId, ex);
            try {
                tx.executeWithoutResult(status -> {
                    final ExportJob failedJob = exportJobRepository.findById(jobId).orElse(job);
                    failedJob.setStatus(ExportStatus.FAILED);
                    failedJob.setErrorMessage(ex.getMessage());
                    failedJob.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
                    exportJobRepository.save(failedJob);
                });
            } catch (Exception persistenceEx) {
                log.error("Failed to persist FAILED status for export job {}", jobId, persistenceEx);
            }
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
