package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxStatus;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.administration.services.OutboxPublisherService;
import ar.edu.utn.frc.tup.p4.configs.OutboxPublisherProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Forwards the pending Outbox rows to Kafka.
 * The payload already holds the envelope built by US-01 T4.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublisherServiceImpl implements OutboxPublisherService {

    /** Access to the Outbox rows. */
    private final OutboxMessageRepository outboxMessageRepository;

    /** Kafka publication client using StringSerializer. */
    private final KafkaTemplate<String, String> kafkaTemplate;

    /** Settings of this publisher. */
    private final OutboxPublisherProperties outboxPublisherProperties;

    /**
     * Publishes the pending batch, from the oldest row to the newest one.
     * Only rows whose backoff window has elapsed are picked.
     */
    @Override
    @Scheduled(
            initialDelayString = "${outbox.publisher.initial-delay-ms}",
            fixedDelayString = "${outbox.publisher.fixed-delay-ms}")
    public void publishPendingMessages() {
        Pageable batch = PageRequest.of(0, outboxPublisherProperties.getBatchSize());
        List<OutboxMessage> pendingMessages = outboxMessageRepository.findReadyToPublish(
                OutboxStatus.PENDING, OffsetDateTime.now(ZoneOffset.UTC), batch);
        for (OutboxMessage pendingMessage : pendingMessages) {
            publishOne(pendingMessage);
        }
    }

    /**
     * Publishes one row using its paramKey as Message Key (CA4).
     *
     * @param message the pending row to publish.
     */
    private void publishOne(OutboxMessage message) {
        try {
            kafkaTemplate
                    .send(outboxPublisherProperties.getTopic(), message.getParamKey(), message.getPayload())
                    .get(outboxPublisherProperties.getSendTimeoutMs(), TimeUnit.MILLISECONDS);
            message.setStatus(OutboxStatus.PUBLISHED);
            message.setPublishedAt(OffsetDateTime.now(ZoneOffset.UTC));
            outboxMessageRepository.save(message);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while publishing outbox message {}",
                    message.getId(), interruptedException);
        } catch (ExecutionException | TimeoutException | RuntimeException publishFailure) {
            log.warn("Failed to publish outbox message {} with key {}",
                    message.getId(), message.getParamKey(), publishFailure);
            handleFailedPublish(message);
        }
    }

    /**
     * Applies the exponential backoff or forwards the row to the Dead Letter Topic
     * once the retry budget is exhausted.
     *
     * @param message the row that failed to be published.
     */
    private void handleFailedPublish(OutboxMessage message) {
        int nextAttempt = message.getRetryCount() + 1;
        if (nextAttempt < outboxPublisherProperties.getMaxRetries()) {
            message.setRetryCount(nextAttempt);
            message.setNextAttemptAt(OffsetDateTime.now(ZoneOffset.UTC).plus(Duration.ofMillis(backoffDelayMillis(nextAttempt))));
            outboxMessageRepository.save(message);
            return;
        }
        sendToDeadLetterTopic(message);
    }

    /**
     * Forwards the row to the Dead Letter Topic. If the DLT is also unavailable,
     * the row keeps the PENDING state so the next cycle retries the DLT.
     *
     * @param message the row that exhausted the retry budget.
     */
    private void sendToDeadLetterTopic(OutboxMessage message) {
        try {
            kafkaTemplate
                    .send(outboxPublisherProperties.getDltTopic(), message.getParamKey(), message.getPayload())
                    .get(outboxPublisherProperties.getSendTimeoutMs(), TimeUnit.MILLISECONDS);
            message.setStatus(OutboxStatus.DEAD_LETTER);
            message.setPublishedAt(OffsetDateTime.now(ZoneOffset.UTC));
            log.warn("Outbox message {} forwarded to DLT {}", message.getId(),
                    outboxPublisherProperties.getDltTopic());
            outboxMessageRepository.save(message);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while forwarding outbox message {} to DLT {}",
                    message.getId(), outboxPublisherProperties.getDltTopic(), interruptedException);
        } catch (ExecutionException | TimeoutException | RuntimeException dltFailure) {
            log.error("Failed to forward outbox message {} to DLT {}",
                    message.getId(), outboxPublisherProperties.getDltTopic(), dltFailure);
            message.setNextAttemptAt(OffsetDateTime.now(ZoneOffset.UTC)
                    .plus(Duration.ofMillis(outboxPublisherProperties.getBackoffMaxMs())));
            outboxMessageRepository.save(message);
        }
    }

    /**
     * Computes the exponential backoff delay for the given attempt, capped at the
     * configured maximum to avoid overflow and unbounded waits.
     *
     * @param attempt the attempt number (1 = first retry).
     * @return the delay in milliseconds.
     */
    private long backoffDelayMillis(int attempt) {
        long backoff = outboxPublisherProperties.getBackoffBaseMs();
        for (int i = 1; i < attempt && backoff < outboxPublisherProperties.getBackoffMaxMs(); i++) {
            backoff = Math.min(backoff * 2L, outboxPublisherProperties.getBackoffMaxMs());
        }
        return Math.min(backoff, outboxPublisherProperties.getBackoffMaxMs());
    }
}
