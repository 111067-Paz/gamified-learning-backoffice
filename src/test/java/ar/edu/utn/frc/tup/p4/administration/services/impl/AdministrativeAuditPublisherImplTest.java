package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.events.OutboxEventRequestDto;
import ar.edu.utn.frc.tup.p4.administration.services.DomainEventOutbox;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit tests for AdministrativeAuditPublisherImpl (S2 2.3).
 */
@ExtendWith(MockitoExtension.class)
class AdministrativeAuditPublisherImplTest {

    @Mock
    private DomainEventOutbox domainEventOutbox;

    private AdministrativeAuditPublisherImpl publisher;

    @BeforeEach
    void setUp() {
        publisher = new AdministrativeAuditPublisherImpl(domainEventOutbox, "identity.audit");
    }

    private static AdministrativeAuditEventDto validEvent() {
        return AdministrativeAuditEventDto.builder()
                .action("LLM_PROVIDER_CREDENTIAL_CREATED")
                .target("LLM_PROVIDER_CREDENTIAL")
                .targetKey("cred-42")
                .oldValue(null)
                .newValue(Map.of("provider", "anthropic", "apiKeyMasked", "sk-****abcd"))
                .actorId("usr-admin-1")
                .actorRole("ADMIN")
                .build();
    }

    private OutboxEventRequestDto capturedRequest() {
        ArgumentCaptor<OutboxEventRequestDto> captor = ArgumentCaptor.forClass(OutboxEventRequestDto.class);
        verify(domainEventOutbox).append(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("publish appends the audit event to the outbox field by field")
    void publish_withValidEvent_appendsRequestFieldByField() {
        // GIVEN
        AdministrativeAuditEventDto event = validEvent();

        // WHEN
        publisher.publish(event);

        // THEN
        OutboxEventRequestDto request = capturedRequest();
        assertEquals("LLM_PROVIDER_CREDENTIAL", request.getAggregateType());
        assertEquals("cred-42", request.getAggregateId());
        assertEquals("usr-admin-1", request.getPartitionKey());
        assertEquals("LLM_PROVIDER_CREDENTIAL_CREATED", request.getEventType());
        assertEquals("identity.audit", request.getTopic());
        assertSame(event, request.getPayload());
    }

    @Test
    @DisplayName("publish accepts an event without the optional fields")
    void publish_withoutOptionalFields_appendsTheEvent() {
        // GIVEN
        AdministrativeAuditEventDto event = AdministrativeAuditEventDto.builder()
                .action("LLM_MODEL_ACTIVATED")
                .target("LLM_MODEL")
                .targetKey("model-7")
                .actorId("usr-admin-1")
                .build();

        // WHEN
        publisher.publish(event);

        // THEN
        OutboxEventRequestDto request = capturedRequest();
        assertEquals("LLM_MODEL_ACTIVATED", request.getEventType());
        assertNull(((AdministrativeAuditEventDto) request.getPayload()).getActorRole());
    }

    @Test
    @DisplayName("publish routes to the configured audit topic")
    void publish_withConfiguredTopic_usesIt() {
        // GIVEN
        AdministrativeAuditPublisherImpl configured =
                new AdministrativeAuditPublisherImpl(domainEventOutbox, "identity.audit.v2");

        // WHEN
        configured.publish(validEvent());

        // THEN
        assertEquals("identity.audit.v2", capturedRequest().getTopic());
    }

    @ParameterizedTest(name = "configured topic \"{0}\" falls back to identity.audit")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("publish never lets a blank topic send the audit to administration.events")
    void publish_withBlankConfiguredTopic_usesDefaultTopic(String configuredTopic) {
        // GIVEN
        AdministrativeAuditPublisherImpl configured =
                new AdministrativeAuditPublisherImpl(domainEventOutbox, configuredTopic);

        // WHEN
        configured.publish(validEvent());

        // THEN
        assertEquals(AdministrativeAuditPublisherImpl.DEFAULT_AUDIT_TOPIC, capturedRequest().getTopic());
    }

    @Test
    @DisplayName("publish rejects a null event without touching the outbox")
    void publish_withNullEvent_throwsIllegalArgumentException() {
        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(null));
        verifyNoInteractions(domainEventOutbox);
    }

    static Stream<Arguments> missingMandatoryFields() {
        Consumer<AdministrativeAuditEventDto> noAction = e -> e.setAction(null);
        Consumer<AdministrativeAuditEventDto> blankAction = e -> e.setAction("  ");
        Consumer<AdministrativeAuditEventDto> noTarget = e -> e.setTarget(null);
        Consumer<AdministrativeAuditEventDto> blankTarget = e -> e.setTarget("");
        Consumer<AdministrativeAuditEventDto> noTargetKey = e -> e.setTargetKey(null);
        Consumer<AdministrativeAuditEventDto> blankTargetKey = e -> e.setTargetKey(" ");
        Consumer<AdministrativeAuditEventDto> noActor = e -> e.setActorId(null);
        Consumer<AdministrativeAuditEventDto> blankActor = e -> e.setActorId("");
        return Stream.of(
                Arguments.of("action null", noAction),
                Arguments.of("action blank", blankAction),
                Arguments.of("target null", noTarget),
                Arguments.of("target blank", blankTarget),
                Arguments.of("targetKey null", noTargetKey),
                Arguments.of("targetKey blank", blankTargetKey),
                Arguments.of("actorId null", noActor),
                Arguments.of("actorId blank", blankActor));
    }

    @ParameterizedTest(name = "{0} is rejected")
    @MethodSource("missingMandatoryFields")
    @DisplayName("publish rejects an event without a mandatory field")
    void publish_withMissingMandatoryField_throwsIllegalArgumentException(
            String scenario, Consumer<AdministrativeAuditEventDto> breakEvent) {
        // GIVEN
        AdministrativeAuditEventDto event = validEvent();
        breakEvent.accept(event);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(event));
        verifyNoInteractions(domainEventOutbox);
    }

    @ParameterizedTest(name = "action \"{0}\" is rejected")
    @ValueSource(strings = {"llm_model_activated", "LlmModelActivated", "1_MODEL_ACTIVATED", "LLM MODEL", "LLM-MODEL"})
    @DisplayName("publish rejects an action that is not SCREAMING_SNAKE_CASE")
    void publish_withMalformedAction_throwsIllegalArgumentException(String action) {
        // GIVEN
        AdministrativeAuditEventDto event = validEvent();
        event.setAction(action);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> publisher.publish(event));
        verifyNoInteractions(domainEventOutbox);
    }
}
