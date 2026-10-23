package ar.edu.utn.frc.tup.p4.administration.services.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.edu.utn.frc.tup.p4.administration.dtos.catalog.ParameterCatalogEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.catalog.ParameterCatalogResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterCatalogSnapshot;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterCapabilityRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterCatalogProducerRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterCatalogSnapshotRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionAttribute;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("ParameterCatalogServiceImpl")
class ParameterCatalogServiceImplTest {
    @Mock
    private ParameterCapabilityRepository capabilityRepository;
    @Mock
    private ParameterCatalogSnapshotRepository snapshotRepository;
    @Mock
    private ParameterCatalogProducerRepository producerRepository;
    @Mock
    private ParameterDefinitionRepository definitionRepository;
    @Mock
    private ParameterCatalogEntryValidator entryValidator;
    private ParameterCatalogServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ParameterCatalogServiceImpl(capabilityRepository, snapshotRepository, producerRepository,
                definitionRepository, entryValidator);
    }

    @Test
    @DisplayName("stores a valid declaration without creating a parameter definition")
    void receive_validDeclaration_persistsOfferedCapabilityOnly() {
        // GIVEN
        ParameterCatalogEventDto event = event(4L, entry("t10.limit", 10));
        when(producerRepository.existsByOwnerMicroserviceAndProducer("T10_ROADMAP", "tema-10-roadmap-service"))
                .thenReturn(true);
        when(entryValidator.isOwnerAllowed("T10_ROADMAP")).thenReturn(true);
        when(entryValidator.isTopicOfOwner("T10_ROADMAP", "roadmap.events")).thenReturn(true);
        when(snapshotRepository.findById("T10_ROADMAP")).thenReturn(Optional.empty());
        when(capabilityRepository.findByOwnerMicroserviceOrderByParamKeyAsc("T10_ROADMAP")).thenReturn(List.of());
        when(definitionRepository.findById("t10.limit")).thenReturn(Optional.empty());
        when(entryValidator.validate(any(), any(), any())).thenReturn(null);

        // WHEN
        service.receive(event, "T10_ROADMAP", "roadmap.events");

        // THEN
        verify(capabilityRepository).save(any());
        verify(snapshotRepository).save(any(ParameterCatalogSnapshot.class));
        verify(definitionRepository, never()).save(any());
    }

    @Test
    @DisplayName("ignores a catalog version that has already been processed")
    void receive_equalCatalogVersion_doesNotChangeCapabilities() {
        // GIVEN
        ParameterCatalogEventDto event = event(3L, entry("t10.limit", 10));
        when(producerRepository.existsByOwnerMicroserviceAndProducer("T10_ROADMAP", "tema-10-roadmap-service"))
                .thenReturn(true);
        when(entryValidator.isOwnerAllowed("T10_ROADMAP")).thenReturn(true);
        when(entryValidator.isTopicOfOwner("T10_ROADMAP", "roadmap.events")).thenReturn(true);
        when(snapshotRepository.findById("T10_ROADMAP")).thenReturn(Optional.of(ParameterCatalogSnapshot.builder()
                .ownerMicroservice("T10_ROADMAP").catalogVersion(3L).rejected(List.of()).build()));

        // WHEN
        service.receive(event, "T10_ROADMAP", "roadmap.events");

        // THEN
        verify(capabilityRepository, never()).save(any());
        verify(snapshotRepository, never()).save(any());
    }

    @Test
    @DisplayName("rejects a catalog sent by a producer not registered for its owner")
    void receive_unregisteredProducer_throwsForDeadLetterHandling() {
        // GIVEN
        ParameterCatalogEventDto event = event(4L, entry("t10.limit", 10));
        when(producerRepository.existsByOwnerMicroserviceAndProducer("T10_ROADMAP", "tema-10-roadmap-service"))
                .thenReturn(false);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.receive(event, "T10_ROADMAP", "roadmap.events"));
        verify(snapshotRepository, never()).save(any());
    }

    @Test
    @DisplayName("rejects a catalog read from the domain topic of another owner")
    void receive_topicOfAnotherOwner_throwsForDeadLetterHandling() {
        // GIVEN
        ParameterCatalogEventDto event = event(4L, entry("t10.limit", 10));
        when(producerRepository.existsByOwnerMicroserviceAndProducer("T10_ROADMAP", "tema-10-roadmap-service"))
                .thenReturn(true);
        when(entryValidator.isOwnerAllowed("T10_ROADMAP")).thenReturn(true);
        when(entryValidator.isTopicOfOwner("T10_ROADMAP", "courses.events")).thenReturn(false);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> service.receive(event, "T10_ROADMAP", "courses.events"));
        verify(snapshotRepository, never()).save(any());
    }

    @Test
    @DisplayName("does not roll back the consumer's transaction when it rejects a catalog")
    void receive_rejectedCatalog_doesNotMarkTheJoinedTransactionRollbackOnly() throws NoSuchMethodException {
        // GIVEN
        Method receive = ParameterCatalogServiceImpl.class.getMethod("receive",
                ParameterCatalogEventDto.class, String.class, String.class);

        // WHEN
        TransactionAttribute attribute = new AnnotationTransactionAttributeSource()
                .getTransactionAttribute(receive, ParameterCatalogServiceImpl.class);

        // THEN
        assertNotNull(attribute);
        assertFalse(attribute.rollbackOn(new IllegalArgumentException("owner does not match topic")));
        assertTrue(attribute.rollbackOn(new IllegalStateException("database down")));
    }

    @Test
    @DisplayName("returns the last processed catalog version in snake_case response DTO")
    void findCapabilities_snapshotExists_returnsOwnerAndVersion() {
        // GIVEN
        when(snapshotRepository.findById("T10_ROADMAP")).thenReturn(Optional.of(ParameterCatalogSnapshot.builder()
                .ownerMicroservice("T10_ROADMAP").catalogVersion(7L).rejected(List.of()).build()));
        when(capabilityRepository.findByOwnerMicroserviceOrderByParamKeyAsc("T10_ROADMAP")).thenReturn(List.of());

        // WHEN
        ParameterCatalogResponseDto response = service.findCapabilities("T10_ROADMAP");

        // THEN
        assertEquals("T10_ROADMAP", response.getOwnerMicroservice());
        assertEquals(7L, response.getCatalogVersion());
        assertEquals(List.of(), response.getParameters());
    }

    private ParameterCatalogEventDto event(long version, ParameterCatalogEventDto.Entry... entries) {
        ParameterCatalogEventDto event = new ParameterCatalogEventDto();
        event.setEventId("evt-1");
        event.setEventType("PARAMETER_CATALOG_DECLARED");
        event.setProducer("tema-10-roadmap-service");
        ParameterCatalogEventDto.Payload payload = new ParameterCatalogEventDto.Payload();
        payload.setOwnerMicroservice("T10_ROADMAP");
        payload.setCatalogVersion(version);
        payload.setParameters(List.of(entries));
        event.setPayload(payload);
        return event;
    }

    private ParameterCatalogEventDto.Entry entry(String key, Object defaultValue) {
        ParameterCatalogEventDto.Entry entry = new ParameterCatalogEventDto.Entry();
        entry.setParamKey(key);
        entry.setName("Limit");
        entry.setDescription("A dynamic limit");
        entry.setParameterType("SYSTEM");
        entry.setValueType("INTEGER");
        entry.setDefaultValue(defaultValue);
        entry.setValidationRules(Map.of("min", 1, "max", 20));
        entry.setReadiness("READY");
        return entry;
    }
}
