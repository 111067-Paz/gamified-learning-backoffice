package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model.LlmModelException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import ar.edu.utn.frc.tup.p4.common.dtos.PageDto;
import ar.edu.utn.frc.tup.p4.common.dtos.PageQueryDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link LlmModelServiceImpl}: null-safe listing and pure
 * delegation to the LLM admin client, including error propagation.
 */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@DisplayName("LlmModelServiceImpl")
class LlmModelServiceImplTest {

    private static final UUID MODEL_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Mock
    private LlmAdminClient client;

    @InjectMocks
    private LlmModelServiceImpl service;

    @Test
    @DisplayName("getModels returns the client list in T07 order inside the envelope with default size 10")
    void getModels_clientReturnsList_returnsEnvelopeKeepingOrder() {
        // GIVEN
        LlmModelDto first = sampleModel(LlmModelStatus.APPROVED);
        LlmModelDto second = sampleModel(LlmModelStatus.ACTIVE);
        List<LlmModelDto> models = List.of(second, first);
        when(client.listEvaluatorModels()).thenReturn(models);

        // WHEN
        PageDto<LlmModelDto> result = service.getModels(new PageQueryDto());

        // THEN
        assertEquals(List.of(second, first), result.getContent());
        assertEquals(0, result.getPage());
        assertEquals(10, result.getSize());
        assertEquals(2L, result.getTotalElements());
        assertEquals(1, result.getTotalPages());
        verify(client).listEvaluatorModels();
    }

    @Test
    @DisplayName("getModels slices the client list with the requested page and size")
    void getModels_pageAndSizeRequested_returnsRequestedSlice() {
        // GIVEN
        List<LlmModelDto> models = List.of(sampleModel(LlmModelStatus.APPROVED),
                sampleModel(LlmModelStatus.ACTIVE), sampleModel(LlmModelStatus.PENDING_REVIEW));
        when(client.listEvaluatorModels()).thenReturn(models);

        // WHEN
        PageDto<LlmModelDto> result = service.getModels(PageQueryDto.builder().page(1).size(2).build());

        // THEN
        assertEquals(List.of(models.get(2)), result.getContent());
        assertEquals(3L, result.getTotalElements());
        assertEquals(2, result.getTotalPages());
    }

    @Test
    @DisplayName("getModels returns an empty envelope when the client returns null")
    void getModels_clientReturnsNull_returnsEmptyEnvelope() {
        // GIVEN
        when(client.listEvaluatorModels()).thenReturn(null);

        // WHEN
        PageDto<LlmModelDto> result = service.getModels(new PageQueryDto());

        // THEN
        assertTrue(result.getContent().isEmpty());
        assertEquals(0L, result.getTotalElements());
        assertEquals(0, result.getTotalPages());
    }

    @Test
    @DisplayName("getModels returns an empty envelope when the client returns an empty list")
    void getModels_clientReturnsEmptyList_returnsEmptyEnvelope() {
        // GIVEN
        when(client.listEvaluatorModels()).thenReturn(List.of());

        // WHEN
        PageDto<LlmModelDto> result = service.getModels(new PageQueryDto());

        // THEN
        assertTrue(result.getContent().isEmpty());
        assertEquals(0L, result.getTotalElements());
    }

    @Test
    @DisplayName("getModels propagates the upstream error even with valid paging")
    void getModels_clientThrows_propagatesException() {
        // GIVEN
        LlmModelException failure = new LlmModelException(HttpStatus.BAD_GATEWAY, "upstream down");
        when(client.listEvaluatorModels()).thenThrow(failure);

        // WHEN
        LlmModelException thrown = assertThrows(LlmModelException.class,
                () -> service.getModels(new PageQueryDto()));

        // THEN
        assertSame(failure, thrown);
    }

    @Test
    @DisplayName("getActiveModel returns the active model reported by the client")
    void getActiveModel_clientHasActiveModel_returnsIt() {
        // GIVEN
        LlmModelDto active = sampleModel(LlmModelStatus.ACTIVE);
        when(client.findActiveModel()).thenReturn(Optional.of(active));

        // WHEN
        Optional<LlmModelDto> result = service.getActiveModel();

        // THEN
        assertEquals(Optional.of(active), result);
    }

    @Test
    @DisplayName("getActiveModel returns empty when the client reports no active model")
    void getActiveModel_clientHasNoActiveModel_returnsEmpty() {
        // GIVEN
        when(client.findActiveModel()).thenReturn(Optional.empty());

        // WHEN
        Optional<LlmModelDto> result = service.getActiveModel();

        // THEN
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("activateModel delegates the id and returns the client result")
    void activateModel_validId_returnsClientResult() {
        // GIVEN
        LlmModelDto activated = sampleModel(LlmModelStatus.ACTIVE);
        when(client.activateModel(MODEL_ID)).thenReturn(activated);

        // WHEN
        LlmModelDto result = service.activateModel(MODEL_ID);

        // THEN
        assertSame(activated, result);
        verify(client).activateModel(MODEL_ID);
    }

    @Test
    @DisplayName("activateModel propagates the client exception with its status and message")
    void activateModel_clientRejectsTransition_propagatesException() {
        // GIVEN
        String message = "Model " + MODEL_ID + " is not approved and cannot be activated";
        when(client.activateModel(MODEL_ID)).thenThrow(new LlmModelException(HttpStatus.CONFLICT, message));

        // WHEN
        LlmModelException exception = assertThrows(LlmModelException.class,
                () -> service.activateModel(MODEL_ID));

        // THEN
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(message, exception.getReason());
    }

    @Test
    @DisplayName("deleteModel delegates the id to the client")
    void deleteModel_validId_delegatesToClient() {
        // GIVEN / WHEN
        service.deleteModel(MODEL_ID);

        // THEN
        verify(client).deleteModel(MODEL_ID);
    }

    @Test
    @DisplayName("deployModel delegates the request and returns the client result")
    void deployModel_validRequest_returnsClientResult() {
        // GIVEN
        DeployModelRequestDto request = DeployModelRequestDto.builder()
                .credentialId(UUID.randomUUID())
                .modelName("claude-sonnet")
                .modelVersion("2026-06")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.20"))
                .maxTokens(800)
                .build();
        LlmModelDto deployed = sampleModel(LlmModelStatus.PENDING_REVIEW);
        when(client.deployModel(request)).thenReturn(deployed);

        // WHEN
        LlmModelDto result = service.deployModel(request);

        // THEN
        assertSame(deployed, result);
        verify(client).deployModel(request);
    }

    private LlmModelDto sampleModel(LlmModelStatus status) {
        return LlmModelDto.builder()
                .id(MODEL_ID)
                .modelName("claude-sonnet")
                .modelVersion("2026-06")
                .function(LlmFunction.EVALUATOR)
                .status(status)
                .build();
    }
}
