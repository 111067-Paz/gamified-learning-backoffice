package ar.edu.utn.frc.tup.p4.configs;

import org.springframework.http.HttpStatus;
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

    /** Organization assigned to rows created before tenant context existed. */
    public static final UUID TUP_ORGANIZATION_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");

    /** Principal type header value of a service credential. */
    private static final String SERVICE_PRINCIPAL_TYPE = "service";

    /** Generic message used when an organization cannot be resolved. */
    private static final String ORGANIZATION_NOT_FOUND = "Resource not found";

    private OrganizationContext() {
    }

    /**
     * Returns the organization supplied by the Gateway for the current request.
     *
     * @return the identifier, or empty for platform and non-request threads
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
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ORGANIZATION_NOT_FOUND, exception);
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
     * Resolves the organization of a catalogue read; a service credential without
     * organization (a background refresh) and a thread outside any request
     * (a scheduled job) read the global catalogue instead.
     *
     * @return the organization, or empty for a service or a job reading the globals
     */
    public static Optional<UUID> organizationOrGlobalForService() {
        Optional<UUID> organizationId = currentOrganizationId();
        if (organizationId.isPresent() || isServiceRequest() || !isRequestThread()) {
            return organizationId;
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, ORGANIZATION_NOT_FOUND);
    }

    private static boolean isRequestThread() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes;
    }

    private static boolean isServiceRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                && SERVICE_PRINCIPAL_TYPE.equalsIgnoreCase(
                        attributes.getRequest().getHeader(GatewayAuthenticationFilter.HEADER_PRINCIPAL_TYPE));
    }

    /**
     * Prevents organization users from reading or changing platform-owned parameters.
     */
    public static void requirePlatformContext() {
        if (currentOrganizationId().isPresent()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, ORGANIZATION_NOT_FOUND);
        }
    }
}
