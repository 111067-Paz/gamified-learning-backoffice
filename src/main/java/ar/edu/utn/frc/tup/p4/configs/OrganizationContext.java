package ar.edu.utn.frc.tup.p4.configs;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

/**
 * Reads the organization context injected by the trusted API Gateway.
 */
public final class OrganizationContext {

    /** Gateway header carrying the verified organization identifier. */
    public static final String ORGANIZATION_HEADER = "X-Organization-Id";

    /** First organization used for events and rows created before organization context existed. */
    public static final UUID TUP_ORGANIZATION_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

    /** Generic message used when an organization cannot be resolved. */
    private static final String ORGANIZATION_NOT_FOUND = "Resource not found";

    private OrganizationContext() {
    }

    /**
     * Returns the organization supplied by the Gateway for the current request.
     *
     * @return the organization identifier, or empty for a platform principal or a non-request thread
     */
    public static Optional<UUID> currentOrganizationId() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return Optional.empty();
        }
        String value = servletAttributes.getRequest().getHeader(ORGANIZATION_HEADER);
        if (!StringUtils.hasText(value)) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(value.trim()));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ORGANIZATION_NOT_FOUND);
        }
    }

    /**
     * Requires an organization context for an organization-owned operation.
     *
     * @return the current organization identifier
     */
    public static UUID requireOrganizationId() {
        return currentOrganizationId()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, ORGANIZATION_NOT_FOUND));
    }

    /**
     * Prevents organization users from reading or changing platform-owned parameters.
     */
    public static void requirePlatformContext() {
        if (currentOrganizationId().isPresent()) {
            throw new AccessDeniedException("Platform scope is required");
        }
    }
}
