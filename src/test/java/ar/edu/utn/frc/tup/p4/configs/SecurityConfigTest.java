package ar.edu.utn.frc.tup.p4.configs;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.DefaultSecurityFilterChain;
import org.springframework.security.web.SecurityFilterChain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the placeholder SecurityConfig (US-03 T1 replaces it with the
 * real Gateway header filter once that PR merges).
 */
class SecurityConfigTest {

    private SecurityConfig securityConfig;
    private HttpSecurity http;

    @BeforeEach
    void setUp() {
        securityConfig = new SecurityConfig();
        http = mock(HttpSecurity.class);
    }

    @Test
    @DisplayName("Con un build exitoso devuelve la cadena de filtros construida")
    void securityFilterChain_buildExitoso_devuelveLaCadenaConstruida() {
        DefaultSecurityFilterChain expectedChain = mock(DefaultSecurityFilterChain.class);
        when(http.csrf(any())).thenReturn(http);
        when(http.authorizeHttpRequests(any())).thenReturn(http);
        when(http.build()).thenReturn(expectedChain);

        SecurityFilterChain result = securityConfig.securityFilterChain(http);

        assertSame(expectedChain, result);
    }

    @Test
    @DisplayName("Con un build fallido envuelve la causa en IllegalStateException")
    void securityFilterChain_buildFalla_lanzaIllegalStateExceptionConLaCausaOriginal() {
        // HttpSecurity#build() ya no declara "throws Exception" en Spring Security 7
        // (Boot 4), pero el catch(Exception) del metodo sigue siendo alcanzable para
        // fallos no checkeados durante la construccion de la cadena.
        RuntimeException buildFailure = new IllegalArgumentException("fallo simulado de configuracion");
        when(http.csrf(any())).thenReturn(http);
        when(http.authorizeHttpRequests(any())).thenReturn(http);
        when(http.build()).thenThrow(buildFailure);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> securityConfig.securityFilterChain(http));

        assertEquals("No se pudo construir la cadena de filtros de seguridad", thrown.getMessage());
        assertSame(buildFailure, thrown.getCause());
    }
}
