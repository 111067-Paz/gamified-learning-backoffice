package ar.edu.utn.frc.tup.p4.configs;

import lombok.NoArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Cliente HTTP hacia el Tema 01 a traves del Gateway (US-03 T2).
 * El Backoffice consume a T01 por REST sincrono; nunca lo invoca de
 * forma directa salteando el Gateway de plataforma.
 */
@Configuration
@EnableConfigurationProperties(T01ClientProperties.class)
@NoArgsConstructor
public class T01ClientConfig {

    /**
     * Declara el cliente REST apuntado al Gateway de plataforma.
     * @param properties parametros de integracion con el Gateway
     * @return cliente REST listo para consumir a T01
     */
    @Bean
    public RestClient identityRestClient(T01ClientProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(properties.getConnectTimeoutMs()));
        requestFactory.setReadTimeout(Duration.ofMillis(properties.getReadTimeoutMs()));
        return RestClient.builder()
                .baseUrl(properties.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
