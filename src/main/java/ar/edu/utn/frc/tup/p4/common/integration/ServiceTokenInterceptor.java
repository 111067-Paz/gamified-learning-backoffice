package ar.edu.utn.frc.tup.p4.common.integration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;

/**
 * Sends the Backoffice's own service token as Bearer. When the peer answers
 * 401 the token expired: it requests a new one once and never loops.
 */
@Slf4j
@RequiredArgsConstructor
public final class ServiceTokenInterceptor implements ClientHttpRequestInterceptor {

    /** Source of the cached client_credentials tokens. */
    private final ServiceTokenProvider tokenProvider;

    /** Service the token is issued for, e.g. llm-service. */
    private final String audience;

    /** Operation the token allows. */
    private final String scope;

    /**
     * {@inheritDoc}
     */
    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        request.getHeaders().setBearerAuth(tokenProvider.tokenFor(audience, scope));
        ClientHttpResponse response = execution.execute(request, body);
        if (!HttpStatus.UNAUTHORIZED.isSameCodeAs(response.getStatusCode())) {
            return response;
        }
        response.close();
        log.info("Peer {} rejected the service token; requesting a new one once", audience);
        tokenProvider.invalidate(audience, scope);
        request.getHeaders().setBearerAuth(tokenProvider.tokenFor(audience, scope));
        return execution.execute(request, body);
    }
}
