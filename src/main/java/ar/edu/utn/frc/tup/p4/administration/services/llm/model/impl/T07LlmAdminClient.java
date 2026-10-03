package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientConfig;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.T07EvaluatorModelDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model.LlmModelException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07ErrorTranslator;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Real {@link LlmAdminClient} over the T07 admin endpoints (contract §2.3):
 * list, active, activate and delete of evaluator models, and deploy through a
 * provider credential. Active only with {@code app.integration.t07.enabled}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.integration.t07.enabled", havingValue = "true")
@RequiredArgsConstructor
public class T07LlmAdminClient implements LlmAdminClient {

    /** Deployed evaluator models of T07. */
    static final String MODELS_PATH = "/evaluator-models";

    /** Active evaluator model, if any. */
    static final String ACTIVE_PATH = MODELS_PATH + "/active";

    /** Activates an evaluator model. */
    static final String ACTIVATE_PATH = MODELS_PATH + "/{id}/activate";

    /** Deploys a model using a provider credential. */
    static final String DEPLOY_PATH = "/provider-credentials/{credentialId}/deployments";

    /** RestClient to the T07 admin endpoints, behind the Gateway. */
    @Qualifier(T07ClientConfig.T07_REST_CLIENT)
    private final RestClient t07RestClient;

    /** Turns T07 problem+json answers into domain exceptions. */
    private final T07ErrorTranslator errorTranslator;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<LlmModelDto> listEvaluatorModels() {
        List<T07EvaluatorModelDto> models = execute(() -> t07RestClient.get().uri(MODELS_PATH)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(new ParameterizedTypeReference<>() {
                }));
        return models.stream().map(this::toDto).toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<LlmModelDto> findActiveModel() {
        try {
            T07EvaluatorModelDto active = execute(() -> t07RestClient.get().uri(ACTIVE_PATH)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                    .body(T07EvaluatorModelDto.class));
            return Optional.of(toDto(active));
        } catch (LlmModelException noActive) {
            if (noActive.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return Optional.empty();
            }
            throw noActive;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto activateModel(UUID modelId) {
        T07EvaluatorModelDto activated = execute(() -> t07RestClient.post()
                .uri(ACTIVATE_PATH, modelId)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(T07EvaluatorModelDto.class));
        return toDto(activated);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteModel(UUID modelId) {
        execute(() -> {
            t07RestClient.delete().uri(MODELS_PATH + "/{id}", modelId)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                    .toBodilessEntity();
            return null;
        });
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public LlmModelDto deployModel(DeployModelRequestDto request) {
        T07EvaluatorModelDto deployed = execute(() -> t07RestClient.post()
                .uri(DEPLOY_PATH, request.getCredentialId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(T07EvaluatorModelDto.class));
        return toDto(deployed);
    }

    /**
     * Runs a call mapping any transport failure to a 503 domain exception.
     *
     * @param call the T07 call
     * @param <T> return type of the call
     * @return the answer of the call
     */
    private <T> T execute(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientException failure) {
            throw errorTranslator.fromIoFailure(failure, LlmModelException::new);
        }
    }

    /**
     * Turns a T07 error answer into the domain exception.
     *
     * @param request the request that failed
     * @param response the T07 error answer
     * @throws IOException when the status cannot be read
     */
    private void throwUpstreamError(HttpRequest request, ClientHttpResponse response) throws IOException {
        log.debug("T07 rejected the call to {}", request.getURI());
        throw errorTranslator.fromResponse(response, LlmModelException::new);
    }

    /**
     * Maps a T07 evaluator model to the frozen facade DTO.
     *
     * @param t07 the model as T07 answers
     * @return the DTO of the ADMIN screen
     */
    private LlmModelDto toDto(T07EvaluatorModelDto t07) {
        return LlmModelDto.builder()
                .id(t07.getDeploymentId())
                .provider(t07.getProvider())
                .modelName(t07.getModel())
                .modelVersion(t07.getVersion())
                .function(LlmFunction.valueOf(t07.getFunction().toUpperCase(Locale.ROOT)))
                .status(LlmModelStatus.valueOf(t07.getStatus().toUpperCase(Locale.ROOT)))
                .temperature(t07.getTemperature())
                .maxTokens(t07.getMaxTokens())
                .build();
    }
}
