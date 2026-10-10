package ar.edu.utn.frc.tup.p4.administration.services.llm.client;

import lombok.NoArgsConstructor;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;

/**
 * Sends the user who started the call as X-Delegated-User, which llm-service
 * requires on the Back Office API and records as the actor (contract C1). A
 * job or a service caller has no user: the header is left out and llm-service
 * answers 403.
 */
@NoArgsConstructor
public final class DelegatedUserInterceptor implements ClientHttpRequestInterceptor {

    /** Header that carries the id of the user to llm-service. */
    public static final String HEADER_DELEGATED_USER = "X-Delegated-User";

    /**
     * {@inheritDoc}
     */
    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        delegatedUser(SecurityContextHolder.getContext().getAuthentication())
                .ifPresent(userId -> request.getHeaders().set(HEADER_DELEGATED_USER, userId));
        return execution.execute(request, body);
    }

    /**
     * Reads the user id of the caller. llm-service only accepts a UUID, and a
     * service principal is named after its service id, so anything else is
     * not a user to delegate.
     *
     * @param authentication the authentication of the current thread, or null
     * @return the user id, empty when the caller is not an authenticated user
     */
    private static Optional<String> delegatedUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || authentication.getName() == null) {
            return Optional.empty();
        }
        String name = authentication.getName().trim();
        try {
            // fromString also takes short forms (1-2-3-4-5); keep the canonical one
            String userId = UUID.fromString(name).toString();
            return userId.equalsIgnoreCase(name) ? Optional.of(userId) : Optional.empty();
        } catch (IllegalArgumentException notAUserId) {
            return Optional.empty();
        }
    }
}
