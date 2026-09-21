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

import java.time.OffsetDateTime;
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

    /** Kafka publication client. */
    private final KafkaTemplate<String, String> kafkaTemplate;

    /** Settings of this publisher. */
    private final OutboxPublisherProperties outboxPublisherProperties;

    /**
     * Publishes the pending batch, from the oldest row to the newest.
     */
    @Override
    @Scheduled(
            initialDelayString = "${outbox.publisher.initial-delay-ms}",
            fixedDelayString = "${outbox.publisher.fixed-delay-ms}")
    public void publishPendingMessages() {
        Pageable batch = PageRequest.of(0, outboxPublisherProperties.getBatchSize());
        List<OutboxMessage> pendingMessages =
                outboxMessageRepository.findByStatusOrderByCreatedAtAsc(OutboxStatus.PENDING, batch);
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
            message.setPublishedAt(OffsetDateTime.now());
            outboxMessageRepository.save(message);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            log.error("Interrupted while publishing outbox message {}",
                    message.getId(), interruptedException);
        } catch (ExecutionException | TimeoutException | RuntimeException publishFailure) {
            log.error("Failed to publish outbox message {} with key {}",
                    message.getId(), message.getParamKey(), publishFailure);
        }
    }
}
