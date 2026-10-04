package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientConfig;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmFunction;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.LlmModelStatus;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.T07DeployModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.model.T07EvaluatorModelDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.model.LlmModelException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07ErrorTranslator;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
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
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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
public class T07LlmAdminClient implements LlmAdminClient {

    /** Deployed evaluator models of T07, relative to the /api/llm base path. */
    static final String MODELS_PATH = "/admin/evaluator-models";

    /** Active evaluator model, if any. */
    static final String ACTIVE_PATH = MODELS_PATH + "/active";

    /** Activates an evaluator model. */
    static final String ACTIVATE_PATH = MODELS_PATH + "/{id}/activate";

    /** Deploys a model using a provider credential. */
    static final String DEPLOY_PATH = "/admin/provider-credentials/{credentialId}/deployments";

    /** Message of a T07 answer that could not be mapped. */
    static final String UNREADABLE_MESSAGE = "The LLM service (T07) answered an unreadable evaluator model";

    /** RestClient to the T07 admin endpoints, behind the Gateway. */
    private final RestClient t07RestClient;

    /** Turns T07 problem+json answers into domain exceptions. */
    private final T07ErrorTranslator errorTranslator;

    /**
     * Creates the real client; the qualifier names the T07 bean of #82.
     *
     * @param restClient client to the T07 admin endpoints
     * @param translator maps upstream errors to domain exceptions
     */
    public T07LlmAdminClient(@Qualifier(T07ClientConfig.T07_REST_CLIENT) RestClient restClient,
                             T07ErrorTranslator translator) {
        this.t07RestClient = restClient;
        this.errorTranslator = translator;
    }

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
        if (models == null) {
            return List.of();
        }
        return models.stream().filter(Objects::nonNull).map(this::toDto).filter(Objects::nonNull).toList();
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
            if (active == null) {
                return Optional.empty();
            }
            return Optional.of(requireReadable(active));
        } catch (LlmModelException noActive) {
            // A Gateway route-not-found also answers 404; distinguishing it from
            // "no active model" needs the problem type of T07 once C1 lands.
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
        return requireReadable(activated);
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
        T07DeployModelRequestDto payload = T07DeployModelRequestDto.builder()
                .model(request.getModelName())
                .version(request.getModelVersion())
                .function(request.getFunction().name())
                .temperature(request.getTemperature())
                .maxTokens(request.getMaxTokens())
                .build();
        T07EvaluatorModelDto deployed = execute(() -> t07RestClient.post()
                .uri(DEPLOY_PATH, request.getCredentialId())
                .contentType(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(T07EvaluatorModelDto.class));
        return requireReadable(deployed);
    }

    /**
     * Runs a call distinguishing a T07 that did not answer from one that
     * answered something the client could not read.
     *
     * @param call the T07 call
     * @param <T> return type of the call
     * @return the answer of the call
     */
    private <T> T execute(Supplier<T> call) {
        try {
            return call.get();
        } catch (ResourceAccessException unreachable) {
            throw errorTranslator.fromIoFailure(unreachable, LlmModelException::new);
        } catch (RestClientException unreadable) {
            log.error("T07 answer does not respect the contract: {}", unreadable.getMessage());
            throw new LlmModelException(HttpStatus.BAD_GATEWAY, UNREADABLE_MESSAGE, unreadable);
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
     * Maps a T07 evaluator model, rejecting one the client cannot represent.
     *
     * @param t07 the model as T07 answers
     * @return the mapped DTO
     */
    private LlmModelDto requireReadable(T07EvaluatorModelDto t07) {
        LlmModelDto mapped = toDto(t07);
        if (mapped == null) {
            throw new LlmModelException(HttpStatus.BAD_GATEWAY, UNREADABLE_MESSAGE);
        }
        return mapped;
    }

    /**
     * Maps a T07 evaluator model, or null when its lifecycle is unknown.
     *
     * @param t07 the model as T07 answers
     * @return the DTO, or null to skip an unrecognized model
     */
    private LlmModelDto toDto(T07EvaluatorModelDto t07) {
        LlmFunction function = parseFunction(t07.getFunction());
        LlmModelStatus status = parseStatus(t07.getStatus());
        if (function == null || status == null) {
            return null;
        }
        return LlmModelDto.builder()
                .id(t07.getDeploymentId())
                .provider(t07.getProvider())
                .modelName(t07.getModel())
                .modelVersion(t07.getVersion())
                .function(function)
                .status(status)
                .temperature(t07.getTemperature())
                .maxTokens(t07.getMaxTokens())
                .build();
    }

    /**
     * Parses a function wire value, or null when it is unknown.
     *
     * @param value the value sent by T07
     * @return the function, or null to skip the model
     */
    private LlmFunction parseFunction(String value) {
        return parseEnum("function", value, LlmFunction.class);
    }

    /**
     * Parses a status wire value, or null when it is unknown.
     *
     * @param value the value sent by T07
     * @return the status, or null to skip the model
     */
    private LlmModelStatus parseStatus(String value) {
        return parseEnum("status", value, LlmModelStatus.class);
    }

    // Parses a wire enum value; a null or unknown value logs a warning and
    // returns null so the model is skipped, never breaking the whole catalog.
    /**
     * @param field the field being parsed, for the log
     * @param value the value sent by T07
     * @param type enum type of the field
     * @param <E> enum type
     * @return the enum value, or null when null or unknown
     */
    private <E extends Enum<E>> E parseEnum(String field, String value, Class<E> type) {
        if (value == null) {
            log.warn("T07 answered an evaluator model without {}; skipped", field);
            return null;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            log.warn("T07 answered an evaluator model with unknown {} '{}'; skipped", field, value);
            return null;
        }
    }
}
