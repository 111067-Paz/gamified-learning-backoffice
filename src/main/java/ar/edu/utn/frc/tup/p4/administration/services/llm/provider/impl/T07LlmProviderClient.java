package ar.edu.utn.frc.tup.p4.administration.services.llm.provider.impl;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientConfig;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.CreateProviderCredentialRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.DiscoveredModelDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderCredentialSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.ProviderSummaryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelRequestDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.llm.provider.TestModelResponseDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.provider.LlmProviderException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07ErrorTranslator;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderClient;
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
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Real {@link LlmProviderClient} communicating with the upstream LLM service
 * (T07) admin endpoints (04-T2): installed providers, provider credentials,
 * model discovery and connectivity testing. Active only when
 * {@code app.integration.t07.enabled=true}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.integration.t07.enabled", havingValue = "true")
public class T07LlmProviderClient implements LlmProviderClient {

    /** Path to list supported LLM providers on T07. */
    static final String PROVIDERS_PATH = "/admin/providers";

    /** Path to manage provider credentials on T07. */
    static final String CREDENTIALS_PATH = "/admin/provider-credentials";

    /** Path to discover models via credential on T07. */
    static final String DISCOVER_MODELS_PATH = CREDENTIALS_PATH + "/{credentialId}/discover-models";

    /** Path to test model connectivity via credential on T07. */
    static final String TEST_MODEL_PATH = CREDENTIALS_PATH + "/{credentialId}/test-model";

    /** Message when T07 returns an unparseable response. */
    static final String UNREADABLE_MESSAGE = "The LLM service (T07) answered an unreadable provider response";

    /** RestClient targeted to T07 behind the API Gateway. */
    private final RestClient t07RestClient;

    /** Translator mapping T07 problem+json responses into domain exceptions. */
    private final T07ErrorTranslator errorTranslator;

    /**
     * Constructs the real provider client with the configured RestClient.
     *
     * @param restClient client bean connecting to T07
     * @param translator error translator for problem+json responses
     */
    public T07LlmProviderClient(@Qualifier(T07ClientConfig.T07_REST_CLIENT) RestClient restClient,
                                T07ErrorTranslator translator) {
        this.t07RestClient = restClient;
        this.errorTranslator = translator;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderSummaryDto> listInstalledProviders() {
        List<ProviderSummaryDto> providers = execute(() -> t07RestClient.get()
                .uri(PROVIDERS_PATH)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(new ParameterizedTypeReference<>() {
                }));
        if (providers == null) {
            return List.of();
        }
        return providers.stream().filter(Objects::nonNull).toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ProviderCredentialSummaryDto> listProviderCredentials() {
        List<ProviderCredentialSummaryDto> credentials = execute(() -> t07RestClient.get()
                .uri(CREDENTIALS_PATH)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(new ParameterizedTypeReference<>() {
                }));
        if (credentials == null) {
            return List.of();
        }
        return credentials.stream().filter(Objects::nonNull).toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProviderCredentialSummaryDto createProviderCredential(CreateProviderCredentialRequestDto request) {
        log.debug("Creating provider credential on T07 for providerKey={}", request.getProviderKey());
        ProviderCredentialSummaryDto created = execute(() -> t07RestClient.post()
                .uri(CREDENTIALS_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(ProviderCredentialSummaryDto.class));
        if (created == null) {
            throw new LlmProviderException(HttpStatus.BAD_GATEWAY, UNREADABLE_MESSAGE);
        }
        return created;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void disableProviderCredential(UUID credentialId) {
        log.debug("Disabling provider credential on T07 credentialId={}", credentialId);
        execute(() -> {
            t07RestClient.delete()
                    .uri(CREDENTIALS_PATH + "/{credentialId}", credentialId)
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
    public List<DiscoveredModelDto> discoverProviderModels(UUID credentialId) {
        log.debug("Discovering models on T07 for credentialId={}", credentialId);
        List<DiscoveredModelDto> models = execute(() -> t07RestClient.post()
                .uri(DISCOVER_MODELS_PATH, credentialId)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(new ParameterizedTypeReference<>() {
                }));
        if (models == null) {
            return List.of();
        }
        return models.stream().filter(Objects::nonNull).toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TestModelResponseDto testProviderModel(UUID credentialId, TestModelRequestDto request) {
        log.debug("Testing model connectivity on T07 for credentialId={}, modelId={}", credentialId, request.getModelId());
        TestModelResponseDto response = execute(() -> t07RestClient.post()
                .uri(TEST_MODEL_PATH, credentialId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                .body(TestModelResponseDto.class));
        if (response == null) {
            throw new LlmProviderException(HttpStatus.BAD_GATEWAY, UNREADABLE_MESSAGE);
        }
        return response;
    }

    /**
     * Runs an HTTP call protecting against IO failures and unreadable
     * responses.
     *
     * @param call the supplier executing the request
     * @param <T>  expected response type
     * @return response value
     */
    private <T> T execute(Supplier<T> call) {
        try {
            return call.get();
        } catch (ResourceAccessException unreachable) {
            throw errorTranslator.fromIoFailure(unreachable, LlmProviderException::new);
        } catch (RestClientException unreadable) {
            log.error("T07 answer does not respect the contract: {}", unreadable.getMessage());
            throw new LlmProviderException(HttpStatus.BAD_GATEWAY, UNREADABLE_MESSAGE, unreadable);
        }
    }

    /**
     * Turns an upstream T07 error response into an
     * {@link LlmProviderException}.
     *
     * @param request  the HTTP request
     * @param response the client HTTP response
     * @throws IOException if response reading fails
     */
    private void throwUpstreamError(HttpRequest request, ClientHttpResponse response) throws IOException {
        log.debug("T07 rejected the call to {}", request.getURI());
        throw errorTranslator.fromResponse(response, LlmProviderException::new);
    }
}
