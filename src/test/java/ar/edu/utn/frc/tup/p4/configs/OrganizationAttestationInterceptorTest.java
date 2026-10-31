package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.reporting.services.OrganizationAttestationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** Covers when the interceptor delegates to the attestation service and that it never blocks a request. */
@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for OrganizationAttestationInterceptor")
class OrganizationAttestationInterceptorTest {

    @Mock
    private OrganizationAttestationService attestationService;

    @InjectMocks
    private OrganizationAttestationInterceptor interceptor;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private static UsernamePasswordAuthenticationToken authenticatedAs(String name) {
        return UsernamePasswordAuthenticationToken.authenticated(name, null,
                AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
    }

    private static MockHttpServletRequest requestWith(String principalType, String organizationId) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, principalType);
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, organizationId);
        return request;
    }

    @Test
    @DisplayName("An authenticated person delegates the raw headers and the request continues")
    void preHandle_authenticatedPerson_attestsAndReturnsTrue() {
        // GIVEN
        String organizationId = UUID.randomUUID().toString();
        SecurityContextHolder.setContext(new SecurityContextImpl(authenticatedAs("person")));

        // WHEN
        boolean proceed = interceptor.preHandle(requestWith("user", organizationId),
                new MockHttpServletResponse(), new Object());

        // THEN
        assertTrue(proceed);
        verify(attestationService).attest("user", organizationId);
    }

    @Test
    @DisplayName("Without an authentication in the context nothing is attested and the request continues")
    void preHandle_noAuthentication_skipsAndReturnsTrue() {
        // GIVEN / WHEN
        boolean proceed = interceptor.preHandle(requestWith("user", UUID.randomUUID().toString()),
                new MockHttpServletResponse(), new Object());

        // THEN
        assertTrue(proceed);
        verifyNoInteractions(attestationService);
    }

    @Test
    @DisplayName("An anonymous authentication is not attested and the request continues")
    void preHandle_anonymousAuthentication_skipsAndReturnsTrue() {
        // GIVEN
        SecurityContextHolder.setContext(new SecurityContextImpl(new AnonymousAuthenticationToken("key",
                "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"))));

        // WHEN
        boolean proceed = interceptor.preHandle(requestWith("user", UUID.randomUUID().toString()),
                new MockHttpServletResponse(), new Object());

        // THEN
        assertTrue(proceed);
        verifyNoInteractions(attestationService);
    }

    @Test
    @DisplayName("An authentication that is not marked authenticated is not attested")
    void preHandle_unauthenticatedToken_skipsAndReturnsTrue() {
        // GIVEN
        SecurityContextHolder.setContext(new SecurityContextImpl(
                UsernamePasswordAuthenticationToken.unauthenticated("person", null)));

        // WHEN
        boolean proceed = interceptor.preHandle(requestWith("user", UUID.randomUUID().toString()),
                new MockHttpServletResponse(), new Object());

        // THEN
        assertTrue(proceed);
        verifyNoInteractions(attestationService);
    }

    @Test
    @DisplayName("Missing headers are delegated as null so the service decides to ignore them")
    void preHandle_personWithoutHeaders_delegatesAndReturnsTrue() {
        // GIVEN
        SecurityContextHolder.setContext(new SecurityContextImpl(authenticatedAs("person")));

        // WHEN
        boolean proceed = interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(),
                new Object());

        // THEN
        assertTrue(proceed);
        verify(attestationService).attest(null, null);
    }

    @Test
    @DisplayName("A service principal is delegated with its type and the service decides to ignore it")
    void preHandle_servicePrincipal_delegatesAndReturnsTrue() {
        // GIVEN
        String organizationId = UUID.randomUUID().toString();
        SecurityContextHolder.setContext(new SecurityContextImpl(authenticatedAs("challenge-service")));

        // WHEN
        boolean proceed = interceptor.preHandle(requestWith("service", organizationId),
                new MockHttpServletResponse(), new Object());

        // THEN
        assertTrue(proceed);
        verify(attestationService).attest("service", organizationId);
    }
}
