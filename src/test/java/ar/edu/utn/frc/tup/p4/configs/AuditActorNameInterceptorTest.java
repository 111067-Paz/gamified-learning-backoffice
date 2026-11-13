package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActorContext;
import ar.edu.utn.frc.tup.p4.administration.services.impl.AuditActorNameLookup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Tests the pre-transaction directory boundary. */
@Tag("unit")
@DisplayName("Audit actor name interceptor")
@ExtendWith(MockitoExtension.class)
class AuditActorNameInterceptorTest {
    /** Directory tenant. */
    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    /** Remote boundary. */
    @Mock
    private AuditActorNameLookup lookup;
    /** Request holder. */
    @Mock
    private AuditActorContext context;
    /** Interceptor under test. */
    @InjectMocks
    private AuditActorNameInterceptor interceptor;

    /** Releases request attributes. */
    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    /** Creates a Gateway person request.
     * @param method HTTP method
     * @return bound request
     */
    private MockHttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/backoffice/parameters");
        request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, "user");
        request.addHeader(GatewayAuthenticationFilter.HEADER_USER_ID, "actor-1");
        request.addHeader(OrganizationContext.ORGANIZATION_HEADER, ORGANIZATION_ID.toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    /** Verifies all mutating verbs resolve once.
     * @param method mutating verb
     */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    @DisplayName("A person mutation resolves one organization-scoped name")
    void preHandle_personMutation_resolvesOnce(String method) {
        // GIVEN
        MockHttpServletRequest request = request(method);
        when(lookup.namesOf(List.of("actor-1"), ORGANIZATION_ID)).thenReturn(Map.of("actor-1", "Ana Gomez"));
        // WHEN
        boolean proceed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
        // THEN
        assertTrue(proceed);
        verify(lookup).namesOf(List.of("actor-1"), ORGANIZATION_ID);
        verifyNoMoreInteractions(lookup);
        verify(context).set("actor-1", "Ana Gomez");
    }

    /** Verifies read methods skip lookup.
     * @param method read verb
     */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS"})
    @DisplayName("Read requests never call the directory")
    void preHandle_readRequest_skipsLookup(String method) {
        // GIVEN
        MockHttpServletRequest request = request(method);
        // WHEN
        boolean proceed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
        // THEN
        assertTrue(proceed);
        verifyNoInteractions(lookup);
    }

    /** Verifies non-person headers skip lookup.
     * @param principal principal header
     */
    @ParameterizedTest
    @ValueSource(strings = {"service", "", "unknown"})
    @DisplayName("Only person principals resolve names")
    void preHandle_nonPerson_skipsLookup(String principal) {
        // GIVEN
        MockHttpServletRequest request = request("POST");
        request.removeHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE);
        if (!principal.isEmpty()) {
            request.addHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE, principal);
        }
        // WHEN
        boolean proceed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
        // THEN
        assertTrue(proceed);
        verifyNoInteractions(lookup);
    }

    /** Verifies missing user ids skip lookup. */
    @Test
    @DisplayName("A missing user identifier skips the directory")
    void preHandle_missingUserId_skipsLookup() {
        // GIVEN
        MockHttpServletRequest request = request("POST");
        request.removeHeader(GatewayAuthenticationFilter.HEADER_USER_ID);
        // WHEN
        boolean proceed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
        // THEN
        assertTrue(proceed);
        verifyNoInteractions(lookup);
    }

    /** Verifies directory failures do not propagate. */
    @Test
    @DisplayName("A failing directory leaves no name and allows the mutation")
    void preHandle_lookupThrows_continuesWithoutName() {
        // GIVEN
        MockHttpServletRequest request = request("POST");
        when(lookup.namesOf(List.of("actor-1"), ORGANIZATION_ID)).thenThrow(new IllegalStateException("Unavailable"));
        // WHEN
        boolean proceed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
        // THEN
        assertTrue(proceed);
        verify(context).clear();
        verifyNoMoreInteractions(context);
    }

    /** Verifies unresolved names remain null. */
    @Test
    @DisplayName("A disabled directory keeps the name null")
    void preHandle_emptyLookup_storesNullName() {
        // GIVEN
        MockHttpServletRequest request = request("POST");
        when(lookup.namesOf(List.of("actor-1"), ORGANIZATION_ID)).thenReturn(Map.of());
        // WHEN
        boolean proceed = interceptor.preHandle(request, new MockHttpServletResponse(), new Object());
        // THEN
        assertTrue(proceed);
        verify(context).set("actor-1", null);
    }

    /** Verifies cleanup even after handler failure. */
    @Test
    @DisplayName("Completion always removes the request state")
    void afterCompletion_handlerFailure_clearsContext() {
        // GIVEN
        MockHttpServletRequest request = request("POST");
        // WHEN
        interceptor.afterCompletion(request, new MockHttpServletResponse(), new Object(), new IllegalStateException());
        // THEN
        verify(context).clear();
    }
}
