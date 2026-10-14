package ar.edu.utn.frc.tup.p4.common.integration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.Objects;
import java.util.function.Function;

/**
 * Sends the Backoffice's own service token as Bearer. When the peer answers
 * 401 the token expired: it requests a new one once and never loops. The
 * scope may depend on the request, for peers that check one per route group.
 */
@Slf4j
public final class ServiceTokenInterceptor implements ClientHttpRequestInterceptor {

    /** Message of a call for which no scope was resolved. */
    static final String MISSING_SCOPE_MESSAGE = "No service token scope was resolved for the call to ";

    /** Source of the cached client_credentials tokens. */
    private final ServiceTokenProvider tokenProvider;

    /** Service the token is issued for, e.g. llm-service. */
    private final String audience;

    /** Operation the token allows, chosen for each request. */
    private final Function<HttpRequest, String> scopeResolver;

    /**
     * Creates the interceptor for a peer that checks a single scope.
     *
     * @param provider source of the cached tokens
     * @param peer service the token is issued for
     * @param scope operation the token allows
     */
    public ServiceTokenInterceptor(ServiceTokenProvider provider, String peer, String scope) {
        this(provider, peer, request -> scope);
    }

    /**
     * Creates the interceptor for a peer that checks one scope per route.
     *
     * @param provider source of the cached tokens
     * @param peer service the token is issued for
     * @param resolver picks the scope of each request
     */
    public ServiceTokenInterceptor(ServiceTokenProvider provider, String peer,
            Function<HttpRequest, String> resolver) {
        this.tokenProvider = Objects.requireNonNull(provider, "provider must not be null");
        this.audience = Objects.requireNonNull(peer, "peer must not be null");
        this.scopeResolver = Objects.requireNonNull(resolver, "resolver must not be null");
    }

    /**
     * {@inheritDoc}
     *
     * @throws ServiceTokenException 502 when no scope is resolved for the call,
     *         a configuration error that must not reach the peer
     */
    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        String scope = scopeResolver.apply(request);
        if (!StringUtils.hasText(scope)) {
            throw new ServiceTokenException(HttpStatus.BAD_GATEWAY, MISSING_SCOPE_MESSAGE + audience, null);
        }
        request.getHeaders().setBearerAuth(tokenProvider.tokenFor(audience, scope));
        ClientHttpResponse response = execution.execute(request, body);
        if (!HttpStatus.UNAUTHORIZED.isSameCodeAs(response.getStatusCode())) {
            return response;
        }
        response.close();
        log.info("Peer {} rejected the service token for {}; requesting a new one once", audience, scope);
        tokenProvider.invalidate(audience, scope);
        request.getHeaders().setBearerAuth(tokenProvider.tokenFor(audience, scope));
        return execution.execute(request, body);
    }
}
