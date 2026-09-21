package ar.edu.utn.frc.tup.p4.reporting.consumers;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;

class ChallengeEventConsumerTest {

    private static final String TOPIC = "challenge.events";
    private static final String VALID_ENVELOPE = "{"
            + "\"eventId\":\"18c9d0e1-f2a3-4456-78bc-901234567890\","
            + "\"eventType\":\"CHALLENGE_COMPLETED\",\"eventVersion\":1,"
            + "\"timestamp\":\"2026-09-19T15:20:00Z\",\"producer\":\"tema-03-desafios\","
            + "\"payload\":{\"intentoId\":\"int-77412\",\"desafioId\":\"des-prog4-001\","
            + "\"studentId\":\"alu-9843\",\"courseId\":\"cur-2026-2w2\",\"resultado\":\"APROBADO\","
            + "\"tiempoResolucionSegundos\":420,\"intentosRealizados\":2,\"usoTutorIa\":true,"
            + "\"cantidadConsultasIa\":3,\"xpGanada\":240,"
            + "\"parametrosAplicados\":{\"xpBase\":250,\"versionXpBase\":2}}}";
    private static final String LEGACY_ENVELOPE_NO_VERSION = "{"
            + "\"eventId\":\"evt-legacy-1\",\"eventType\":\"CHALLENGE_COMPLETED\","
            + "\"timestamp\":\"2026-09-19T15:20:00Z\",\"producer\":\"tema-03-desafios\","
            + "\"payload\":{\"intentoId\":\"int-1\",\"studentId\":\"alu-1\",\"courseId\":\"cur-1\","
            + "\"xpGanada\":100}}";
    private static final String UNHANDLED_EVENT_TYPE = "{"
            + "\"eventId\":\"evt-2\",\"eventType\":\"CHALLENGE_STARTED\","
            + "\"timestamp\":\"2026-09-19T15:20:00Z\",\"producer\":\"tema-03-desafios\",\"payload\":{}}";
    private static final String MALFORMED_ENVELOPE = "{ not a json }";
    private static final String MISSING_EVENT_ID = "{\"eventType\":\"CHALLENGE_COMPLETED\",\"payload\":{}}";
    private static final String MALFORMED_PAYLOAD = "{\"eventId\":\"evt-3\",\"eventType\":\"CHALLENGE_COMPLETED\","
            + "\"payload\":\"not-an-object\"}";

    private ChallengeEventConsumer challengeEventConsumer;

    @BeforeEach
    void setUp() {
        challengeEventConsumer = new ChallengeEventConsumer(new ObjectMapper());
    }

    private ConsumerRecord<String, String> record(String key, String value) {
        return new ConsumerRecord<>(TOPIC, 0, 0L, key, value);
    }

    @Test
    @DisplayName("A valid CHALLENGE_COMPLETED envelope is accepted without throwing")
    void onChallengeEvent_validChallengeCompleted_doesNotThrow() {
        assertThatCode(() -> challengeEventConsumer.onChallengeEvent(record("alu-9843", VALID_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("An envelope without eventVersion (legacy 5-field format) is still accepted")
    void onChallengeEvent_envelopeWithoutEventVersion_doesNotThrow() {
        assertThatCode(() -> challengeEventConsumer.onChallengeEvent(record("alu-1", LEGACY_ENVELOPE_NO_VERSION)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("An unhandled eventType is logged and does not throw")
    void onChallengeEvent_unhandledEventType_doesNotThrow() {
        assertThatCode(() -> challengeEventConsumer.onChallengeEvent(record("alu-1", UNHANDLED_EVENT_TYPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A malformed envelope is logged and does not throw")
    void onChallengeEvent_malformedEnvelope_doesNotThrow() {
        assertThatCode(() -> challengeEventConsumer.onChallengeEvent(record(null, MALFORMED_ENVELOPE)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("An envelope missing eventId is logged and does not throw")
    void onChallengeEvent_missingEventId_doesNotThrow() {
        assertThatCode(() -> challengeEventConsumer.onChallengeEvent(record(null, MISSING_EVENT_ID)))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("A payload that cannot be mapped to ChallengeCompletedPayload is logged and does not throw")
    void onChallengeEvent_malformedPayload_doesNotThrow() {
        assertThatCode(() -> challengeEventConsumer.onChallengeEvent(record("alu-1", MALFORMED_PAYLOAD)))
                .doesNotThrowAnyException();
    }
}
