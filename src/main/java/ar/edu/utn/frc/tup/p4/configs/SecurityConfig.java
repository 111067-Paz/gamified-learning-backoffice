package ar.edu.utn.frc.tup.p4.configs;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Placeholder temporal.
 * Ver US-03 T1: filtro real de headers del gateway.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * Permite todas las requests sin autenticar (placeholder, ver US-03 T1).
     * @param http el builder de configuracion HTTP de Spring Security.
     * @return la cadena de filtros configurada.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        try {
            http
                    .csrf(csrf -> csrf.disable())
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        } catch (Exception buildException) {
            throw new IllegalStateException("No se pudo construir la cadena de filtros de seguridad", buildException);
        }
    }
}
