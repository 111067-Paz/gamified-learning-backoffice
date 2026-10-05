package ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.impl;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientConfig;
import ar.edu.utn.frc.tup.p4.administration.exceptions.llm.calibration.LlmCalibrationException;
import ar.edu.utn.frc.tup.p4.administration.services.llm.calibration.LlmCalibrationClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.client.T07ErrorTranslator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Real {@link LlmCalibrationClient} over the institutional calibration endpoints
 * of T07: the profile as T07 sends it. Active only with
 * {@code app.integration.t07.enabled}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "app.integration.t07.enabled", havingValue = "true")
public class T07LlmCalibrationClient implements LlmCalibrationClient {

    /** Institutional calibration profile of T07, relative to the /api/llm base path. */
    static final String PROFILE_PATH = "/admin/institutional-calibration/profile";

    /** Message of a T07 answer that could not be read as an object. */
    static final String UNREADABLE_MESSAGE = "The LLM service (T07) answered an unreadable calibration profile";

    /** RestClient to the T07 endpoints, behind the Gateway. */
    private final RestClient t07RestClient;

    /** Turns T07 problem+json answers into domain exceptions. */
    private final T07ErrorTranslator errorTranslator;

    /**
     * Creates the real client; the qualifier names the T07 bean.
     *
     * @param restClient client to the T07 endpoints
     * @param translator maps upstream errors to domain exceptions
     */
    public T07LlmCalibrationClient(@Qualifier(T07ClientConfig.T07_REST_CLIENT) RestClient restClient,
                                   T07ErrorTranslator translator) {
        this.t07RestClient = restClient;
        this.errorTranslator = translator;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<Map<String, Object>> findInstitutionalProfile() {
        try {
            Map<String, Object> profile = execute(() -> t07RestClient.get().uri(PROFILE_PATH)
                    .retrieve()
                    .onStatus(HttpStatusCode::isError, this::throwUpstreamError)
                    .body(new ParameterizedTypeReference<>() {
                    }));
            return Optional.ofNullable(profile);
        } catch (LlmCalibrationException noProfile) {
            // A Gateway route-not-found also answers 404; telling it apart from
            // "no profile configured" needs the problem type of T07.
            if (noProfile.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
                return Optional.empty();
            }
            throw noProfile;
        }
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
            throw errorTranslator.fromIoFailure(unreachable, LlmCalibrationException::new);
        } catch (RestClientException unreadable) {
            log.error("T07 answer does not respect the contract: {}", unreadable.getMessage());
            throw new LlmCalibrationException(HttpStatus.BAD_GATEWAY, UNREADABLE_MESSAGE, unreadable);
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
        throw errorTranslator.fromResponse(response, LlmCalibrationException::new);
    }
}
