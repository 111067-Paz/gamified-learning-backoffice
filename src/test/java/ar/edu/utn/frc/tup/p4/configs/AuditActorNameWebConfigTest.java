package ar.edu.utn.frc.tup.p4.configs;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/** Verifies path scoping and ordering independent of configuration discovery. */
@Tag("unit")
@DisplayName("Audit actor interceptor registration")
@ExtendWith(MockitoExtension.class)
class AuditActorNameWebConfigTest {
    /** Actor interceptor. */
    @Mock
    private AuditActorNameInterceptor interceptor;
    /** Organization interceptor, registered at default order zero. */
    @Mock
    private OrganizationAttestationInterceptor organizationInterceptor;
    /** API prefix settings. */
    @Mock
    private Environment environment;
    /** Configuration under test. */
    @InjectMocks
    private AuditActorNameWebConfig configuration;

    /** Verifies explicit ordering and private path scoping. */
    @Test
    @DisplayName("Actor resolution follows organization attestation only on private paths")
    void addInterceptors_reverseRegistration_ordersAfterOrganization() {
        // GIVEN
        when(environment.getRequiredProperty("app.api.private-path")).thenReturn("/private");
        ExposedRegistry registry = new ExposedRegistry();
        // WHEN
        configuration.addInterceptors(registry);
        new OrganizationAttestationWebConfig(organizationInterceptor, environment).addInterceptors(registry);
        // THEN
        List<Object> registrations = registry.registered();
        assertSame(organizationInterceptor, registrations.getFirst());
        MappedInterceptor mapped = (MappedInterceptor) registrations.getLast();
        assertSame(interceptor, mapped.getInterceptor());
        MockHttpServletRequest privateRequest = new MockHttpServletRequest("POST", "/private/x");
        ServletRequestPathUtils.parseAndCache(privateRequest);
        MockHttpServletRequest publicRequest = new MockHttpServletRequest("POST", "/public/x");
        ServletRequestPathUtils.parseAndCache(publicRequest);
        assertTrue(mapped.matches(privateRequest));
        assertFalse(mapped.matches(publicRequest));
    }

    /** Exposes the actual MVC-sorted registrations. */
    private static final class ExposedRegistry extends InterceptorRegistry {
        /** Returns registrations after MVC sorting.
         * @return ordered interceptors
         */
        private List<Object> registered() {
            return getInterceptors();
        }
    }
}

