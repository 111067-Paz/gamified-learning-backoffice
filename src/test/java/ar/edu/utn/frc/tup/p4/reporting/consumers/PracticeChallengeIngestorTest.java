package ar.edu.utn.frc.tup.p4.reporting.consumers;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@Tag("unit")
class PracticeChallengeIngestorTest {

    private static final ConsumerRecord<String, String> RECORD =
            new ConsumerRecord<>("challenges.events", 0, 0L, "alu-1", "{}");

    @Mock
    private RawEnvelopeIngestor rawEnvelopeIngestor;

    @ParameterizedTest
    @ValueSource(strings = {"tema-05-practice-service", "THEME-05-PRACTICE-SERVICE", " tema-05-practicos "})
    @DisplayName("A tema-05 or THEME-05 producer is practice-service, in any case and with spaces around")
    void isPracticeProducer_t05Producer_returnsTrue(String producer) {
        // GIVEN
        PracticeChallengeIngestor ingestor = new PracticeChallengeIngestor(rawEnvelopeIngestor, true);

        // WHEN
        boolean practice = ingestor.isPracticeProducer(producer);

        // THEN
        assertThat(practice).isTrue();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"THEME-02-CHALLENGE-ENGINE", "tema-03-desafios", "tema-050-other", "tema-05-",
        "my-tema-05-service"})
    @DisplayName("Any other producer, or none, is not practice-service")
    void isPracticeProducer_otherProducer_returnsFalse(String producer) {
        // GIVEN
        PracticeChallengeIngestor ingestor = new PracticeChallengeIngestor(rawEnvelopeIngestor, true);

        // WHEN
        boolean practice = ingestor.isPracticeProducer(producer);

        // THEN
        assertThat(practice).isFalse();
    }

    @Test
    @DisplayName("With the T05 flag on the record is stored with its team and consumer name")
    void ingest_enabled_delegatesWithT05() {
        // GIVEN
        PracticeChallengeIngestor ingestor = new PracticeChallengeIngestor(rawEnvelopeIngestor, true);

        // WHEN
        ingestor.ingest(RECORD);

        // THEN
        verify(rawEnvelopeIngestor).ingest(RECORD, PracticeChallengeIngestor.SOURCE_TEAM,
                PracticeChallengeIngestor.CONSUMER_NAME);
    }

    @Test
    @DisplayName("With the T05 flag off the record is dropped")
    void ingest_disabled_dropsTheRecord() {
        // GIVEN
        PracticeChallengeIngestor ingestor = new PracticeChallengeIngestor(rawEnvelopeIngestor, false);

        // WHEN
        ingestor.ingest(RECORD);

        // THEN
        verifyNoInteractions(rawEnvelopeIngestor);
    }
}
