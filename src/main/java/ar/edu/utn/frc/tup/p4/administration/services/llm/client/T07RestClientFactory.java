package ar.edu.utn.frc.tup.p4.administration.services.llm.client;

import ar.edu.utn.frc.tup.p4.administration.configs.llm.client.T07ClientProperties;
import ar.edu.utn.frc.tup.p4.common.integration.IdempotentRetryInterceptor;
import ar.edu.utn.frc.tup.p4.common.integration.RequestIdPropagationInterceptor;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenInterceptor;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Builds the RestClient to llm-service admin endpoints through the Gateway:
 * base URL with the admin prefix, timeouts, X-Request-Id, service token and
 * retry of reads only. The interceptors run in that order.
 */
public final class T07RestClientFactory {

    /**
     * Not instantiable: it only holds the factory method.
     */
    private T07RestClientFactory() {
        // Utility class: only the static factory method is used.
    }

    /**
     * Creates the client from a Spring-managed builder.
     *
     * @param builder builder that already propagates traceparent
     * @param gatewayBaseUrl base URL of the platform Gateway
     * @param properties settings of the T07 client
     * @param tokenProvider source of the Backoffice service token
     * @return the client; paths are relative to the admin prefix
     */
    public static RestClient create(RestClient.Builder builder, String gatewayBaseUrl,
            T07ClientProperties properties, ServiceTokenProvider tokenProvider) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(properties.getReadTimeoutMs()));
        return builder
                .baseUrl(stripTrailingSlash(gatewayBaseUrl) + properties.getAdminPath())
                .requestFactory(requestFactory)
                .requestInterceptor(new RequestIdPropagationInterceptor())
                .requestInterceptor(new ServiceTokenInterceptor(
                        tokenProvider, properties.getAudience(), properties.getScope()))
                .requestInterceptor(new IdempotentRetryInterceptor(
                        properties.getMaxReadAttempts(), Duration.ofMillis(properties.getRetryBackoffMs())))
                .build();
    }

    /**
     * Removes a trailing slash so the admin prefix is not doubled.
     *
     * @param url the Gateway base URL
     * @return the URL without a trailing slash
     */
    private static String stripTrailingSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
