package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.events.GlobalConfigurationChangedPayloadDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxMessage;
import ar.edu.utn.frc.tup.p4.administration.entities.OutboxStatus;
import ar.edu.utn.frc.tup.p4.administration.repositories.OutboxMessageRepository;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterChangeRecorder;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Builds the platform event envelope of a parameter change and stores it as
 * a PENDING Transactional Outbox row (US-01 T4). The outbox publisher
 * forwards the row to Kafka.
 */
@Service
@RequiredArgsConstructor
public class ParameterChangeRecorderImpl implements ParameterChangeRecorder {

    /**
     * Aggregate type stored in the outbox row.
     */
    public static final String AGGREGATE_TYPE = "GlobalParameter";

    /**
     * Event type of a parameter change.
     * PROVISIONAL: the final name is registered with T11 (G1/G4).
     */
    public static final String EVENT_TYPE = "GLOBAL_CONFIGURATION_CHANGED";

    /**
     * Version of the event contract, as agreed with T11: only version 1 is emitted.
     */
    public static final int EVENT_VERSION = 1;

    /**
     * Canonical producer name agreed with T11 (tema-XX-service-name). A
     * constant on purpose: it differs from spring.application.name.
     */
    public static final String PRODUCER = "tema-12-backoffice-service";

    /**
     * Role of the actor. Only ADMIN can modify a parameter, so it is always ADMIN.
     */
    public static final String ACTOR_ROLE = "ADMIN";

    /**
     * Header of the current request that carries the correlation identifier.
     */
    private static final String REQUEST_ID_HEADER = "X-Request-Id";

    /**
     * Outbox rows repository.
     */
    private final OutboxMessageRepository outboxMessageRepository;

    /**
     * JSON mapper used to serialize the envelope.
     */
    private final ObjectMapper objectMapper;

    // Joins the caller's transaction and fails fast without one, so the change
    // and its event are always saved together. Throws IllegalArgumentException
    // for a null parameter and IllegalStateException if serialization fails.
    /**
     * {@inheritDoc}
     */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(GlobalParameter savedParameter, Integer previousVersion) {
        if (savedParameter == null) {
            throw new IllegalArgumentException("The saved parameter must not be null");
        }

        GlobalConfigurationChangedPayloadDto payload = GlobalConfigurationChangedPayloadDto.builder()
                .paramKey(savedParameter.getParamKey())
                .value(savedParameter.getValue())
                .newValue(savedParameter.getValue())
                .oldValue(null)
                .version(savedParameter.getVersion())
                .previousVersion(previousVersion)
                .actorId(savedParameter.getUpdatedBy())
                .changedBy(savedParameter.getUpdatedBy())
                .changedAt(Instant.now().toString())
                .role(ACTOR_ROLE)
                .correlationId(currentRequestId())
                .build();

        OutboxMessage message = new OutboxMessage();
        message.setAggregateType(AGGREGATE_TYPE);
        message.setAggregateId(savedParameter.getParamKey());
        message.setParamKey(savedParameter.getParamKey());
        message.setEventType(EVENT_TYPE);
        message.setPayload(buildEnvelope(payload));
        message.setStatus(OutboxStatus.PENDING);
        message.setCreatedAt(OffsetDateTime.now());
        // Trace context left in the MDC by the Gateway filter (US-02 T11).
        message.setRequestId(MDC.get(GatewayAuthenticationFilter.MDC_REQUEST_ID));
        message.setTraceparent(MDC.get(GatewayAuthenticationFilter.MDC_TRACEPARENT));

        outboxMessageRepository.save(message);
    }

    /**
     * Builds the six-field platform envelope and serializes it as JSON; the
     * only method to replace once the official envelope class is available.
     *
     * @param payload business payload of the event
     * @return the serialized envelope
     */
    private String buildEnvelope(GlobalConfigurationChangedPayloadDto payload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", UUID.randomUUID().toString());
        envelope.put("event_type", EVENT_TYPE);
        envelope.put("event_version", EVENT_VERSION);
        envelope.put("timestamp", Instant.now().toString());
        envelope.put("producer", PRODUCER);
        envelope.put("payload", payload);
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The parameter change event could not be serialized", e);
        }
    }

    /**
     * Reads the correlation identifier from the current HTTP request.
     *
     * @return the X-Request-Id header, or null outside a request
     */
    private String currentRequestId() {
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (requestAttributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest().getHeader(REQUEST_ID_HEADER);
        }
        return null;
    }
}
