package ar.edu.utn.frc.tup.p4.common.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the retry of idempotent reads (04-T1).
 */
@Tag("unit")
public class IdempotentRetryInterceptorTest {

    private static final URI MODELS_URI = URI.create("http://gateway.test/api/llm/admin/models");

    @Test
    @DisplayName("The constructor rejects zero attempts")
    void constructor_zeroAttempts_throwsIllegalArgument() {
        // GIVEN
        Duration noPause = Duration.ZERO;

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> new IdempotentRetryInterceptor(0, noPause));
    }

    @Test
    @DisplayName("The constructor rejects a negative pause")
    void constructor_negativePause_throwsIllegalArgument() {
        // GIVEN
        Duration negative = Duration.ofMillis(-1);

        // WHEN / THEN
        assertThrows(IllegalArgumentException.class, () -> new IdempotentRetryInterceptor(2, negative));
    }

    @Test
    @DisplayName("A HEAD is retried like a GET and waits the configured pause")
    void intercept_headUnavailableWithPause_retriesAfterWaiting() throws IOException {
        // GIVEN
        IdempotentRetryInterceptor interceptor = new IdempotentRetryInterceptor(2, Duration.ofMillis(50));
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any()))
                .thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.SERVICE_UNAVAILABLE))
                .thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.OK));
        long start = System.nanoTime();

        // WHEN
        int status = interceptor.intercept(new MockClientHttpRequest(HttpMethod.HEAD, MODELS_URI), new byte[0],
                execution).getStatusCode().value();

        // THEN
        assertEquals(HttpStatus.OK.value(), status);
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() >= 50);
        verify(execution, times(2)).execute(any(), any());
    }

    @Test
    @DisplayName("A pause interrupted keeps the interrupt flag and fails with an I/O error")
    void intercept_interruptedDuringPause_throwsInterruptedIo() throws IOException {
        // GIVEN
        IdempotentRetryInterceptor interceptor = new IdempotentRetryInterceptor(2, Duration.ofSeconds(5));
        ClientHttpRequestExecution execution = mock(ClientHttpRequestExecution.class);
        when(execution.execute(any(), any()))
                .thenReturn(new MockClientHttpResponse(new byte[0], HttpStatus.SERVICE_UNAVAILABLE));
        Thread.currentThread().interrupt();

        // WHEN
        assertThrows(IOException.class, () -> interceptor.intercept(
                new MockClientHttpRequest(HttpMethod.GET, MODELS_URI), new byte[0], execution));

        // THEN
        assertTrue(Thread.interrupted());
    }
}
