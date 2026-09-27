package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.entities.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model.LlmModelException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link LlmModelServiceImpl}: null-safe orchestration and
 * validation over the LLM admin client.
 */
@ExtendWith(MockitoExtension.class)
class LlmModelServiceImplTest {

    @Mock
    private LlmAdminClient client;

    private LlmModelServiceImpl service;

    private LlmModelServiceImpl buildService() {
        return new LlmModelServiceImpl(client);
    }

    @Test
    @DisplayName("getModels returns the client list")
    void getModels_clientReturnsList_returnsIt() {
        // GIVEN a client that returns one model
        LlmModelDto model = LlmModelDto.builder().id(UUID.randomUUID()).modelName("claude-sonnet").build();
        when(client.listEvaluatorModels()).thenReturn(List.of(model));
        service = buildService();

        // WHEN
        List<LlmModelDto> result = service.getModels();

        // THEN
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getModelName()).isEqualTo("claude-sonnet");
    }

    @Test
    @DisplayName("getModels is null-safe")
    void getModels_clientReturnsNull_returnsEmptyList() {
        // GIVEN a client returning null
        when(client.listEvaluatorModels()).thenReturn(null);
        service = buildService();

        // WHEN
        List<LlmModelDto> result = service.getModels();

        // THEN
        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("getActiveModel delegates to the client")
    void getActiveModel_clientHasModel_returnsIt() {
        // GIVEN an active model in the client
        LlmModelDto active = LlmModelDto.builder().id(UUID.randomUUID()).status(LlmModelStatus.ACTIVE).build();
        when(client.findActiveModel()).thenReturn(Optional.of(active));
        service = buildService();

        // WHEN
        Optional<LlmModelDto> result = service.getActiveModel();

        // THEN
        assertThat(result).isPresent();
        assertThat(result.get().getStatus()).isEqualTo(LlmModelStatus.ACTIVE);
    }

    @Test
    @DisplayName("activateModel with a null id throws LlmModelException")
    void activateModel_nullId_throwsModelException() {
        // GIVEN
        service = buildService();

        // WHEN / THEN
        assertThatThrownBy(() -> service.activateModel(null)).isInstanceOf(LlmModelException.class);
    }

    @Test
    @DisplayName("activateModel delegates to the client")
    void activateModel_validId_delegates() {
        // GIVEN
        UUID id = UUID.randomUUID();
        LlmModelDto activated = LlmModelDto.builder().id(id).status(LlmModelStatus.ACTIVE).build();
        when(client.activateModel(id)).thenReturn(activated);
        service = buildService();

        // WHEN
        LlmModelDto result = service.activateModel(id);

        // THEN
        assertThat(result.getStatus()).isEqualTo(LlmModelStatus.ACTIVE);
        verify(client).activateModel(id);
    }

    @Test
    @DisplayName("deleteModel with a null id throws LlmModelException")
    void deleteModel_nullId_throwsModelException() {
        // GIVEN
        service = buildService();

        // WHEN / THEN
        assertThatThrownBy(() -> service.deleteModel(null)).isInstanceOf(LlmModelException.class);
    }

    @Test
    @DisplayName("deleteModel delegates to the client")
    void deleteModel_validId_delegates() {
        // GIVEN
        UUID id = UUID.randomUUID();
        service = buildService();

        // WHEN
        service.deleteModel(id);

        // THEN
        verify(client).deleteModel(id);
    }

    @Test
    @DisplayName("deployModel with a null request throws LlmModelException")
    void deployModel_nullRequest_throwsModelException() {
        // GIVEN
        service = buildService();

        // WHEN / THEN
        assertThatThrownBy(() -> service.deployModel(null)).isInstanceOf(LlmModelException.class);
    }

    @Test
    @DisplayName("deployModel without a credential throws LlmModelException")
    void deployModel_missingCredential_throwsModelException() {
        // GIVEN
        service = buildService();
        DeployModelRequestDto request = DeployModelRequestDto.builder()
                .modelName("claude-sonnet")
                .modelVersion("2026-06")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.20"))
                .maxTokens(800)
                .build();

        // WHEN / THEN
        assertThatThrownBy(() -> service.deployModel(request)).isInstanceOf(LlmModelException.class);
    }

    @Test
    @DisplayName("deployModel with a valid request delegates to the client")
    void deployModel_validRequest_delegates() {
        // GIVEN
        DeployModelRequestDto request = DeployModelRequestDto.builder()
                .credentialId(UUID.randomUUID())
                .modelName("claude-sonnet")
                .modelVersion("2026-06")
                .function(LlmFunction.EVALUATOR)
                .temperature(new BigDecimal("0.20"))
                .maxTokens(800)
                .build();
        LlmModelDto deployed = LlmModelDto.builder().modelName("claude-sonnet").status(LlmModelStatus.PENDING_REVIEW).build();
        when(client.deployModel(request)).thenReturn(deployed);
        service = buildService();

        // WHEN
        LlmModelDto result = service.deployModel(request);

        // THEN
        assertThat(result.getModelName()).isEqualTo("claude-sonnet");
        verify(client).deployModel(request);
    }
}
