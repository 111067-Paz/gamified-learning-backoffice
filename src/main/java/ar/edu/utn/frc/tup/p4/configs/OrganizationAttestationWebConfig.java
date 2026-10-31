package ar.edu.utn.frc.tup.p4.configs;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Registers the organization attestation interceptor for every MVC handler. */
@Configuration
@RequiredArgsConstructor
public class OrganizationAttestationWebConfig implements WebMvcConfigurer {

    /** Registers the organization the Gateway attested for authenticated people. */
    private final OrganizationAttestationInterceptor organizationAttestationInterceptor;

    @Override
    public final void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(organizationAttestationInterceptor);
    }
}
