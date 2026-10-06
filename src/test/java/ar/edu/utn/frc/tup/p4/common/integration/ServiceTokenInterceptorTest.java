package ar.edu.utn.frc.tup.p4.common.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

import java.io.IOException;
import java.net.URI;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the service token interceptor: fixed scope, scope per
 * request, and the single renewal on 401 for the same scope.
 */
@Tag("unit")
class ServiceTokenInterceptorTest {

    private static final String AUDIENCE = "llm-service";
    private static final URI PROFILE_URI =
            URI.create("http://gateway.test/api/llm/admin/institutional-calibration/profile");

    @Test
    @DisplayName("A fixed scope is used for every request")
    void intercept_fixedScope_sendsTheTokenOfThatScope() throws IOException {
        // GIVEN
        ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
        when(tokens.tokenFor(AUDIENCE, "users.profile.read")).thenReturn("tok-fixed");
        ServiceTokenInterceptor interceptor = new ServiceTokenInterceptor(tokens, AUDIENCE, "users.profile.read");
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.OK));
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, PROFILE_URI);

        // WHEN
        int status = interceptor.intercept(request, new byte[0], execution).getStatusCode().value();

        // THEN
        assertEquals(HttpStatus.OK.value(), status);
        assertEquals("Bearer tok-fixed", request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        verify(tokens, never()).invalidate(any(), any());
    }

    @Test
    @DisplayName("The scope resolver picks the token of each request")
    void intercept_scopeResolver_sendsTheTokenOfTheResolvedScope() throws IOException {
        // GIVEN
        ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
        when(tokens.tokenFor(AUDIENCE, "llm.institutional-calibration.manage")).thenReturn("tok-inst");
        ServiceTokenInterceptor interceptor = new ServiceTokenInterceptor(tokens, AUDIENCE,
                request -> "llm.institutional-calibration.manage");
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any())).thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.OK));
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, PROFILE_URI);

        // WHEN
        interceptor.intercept(request, new byte[0], execution);

        // THEN
        assertEquals("Bearer tok-inst", request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
    }

    @Test
    @DisplayName("A 401 renews the token of the same scope once and repeats the call")
    void intercept_peerAnswers401_renewsTheSameScopeOnce() throws IOException {
        // GIVEN
        ServiceTokenProvider tokens = mock(ServiceTokenProvider.class);
        when(tokens.tokenFor(AUDIENCE, "llm.golden-set.manage")).thenReturn("tok-old", "tok-new");
        ServiceTokenInterceptor interceptor = new ServiceTokenInterceptor(tokens, AUDIENCE,
                request -> "llm.golden-set.manage");
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any()))
                .thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.UNAUTHORIZED))
                .thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.OK));
        MockClientHttpRequest request = new MockClientHttpRequest(HttpMethod.GET, PROFILE_URI);

        // WHEN
        int status = interceptor.intercept(request, new byte[0], execution).getStatusCode().value();

        // THEN
        assertEquals(HttpStatus.OK.value(), status);
        assertEquals("Bearer tok-new", request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION));
        verify(tokens, times(1)).invalidate(AUDIENCE, "llm.golden-set.manage");
        verify(execution, times(2)).execute(any(), any());
    }
}
