package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.UpstreamErrorDto;
import ar.edu.utn.frc.tup.p4.administration.exceptions.IdentityServiceException;
import ar.edu.utn.frc.tup.p4.administration.services.IdentityAuditClient;
import ar.edu.utn.frc.tup.p4.configs.GatewayAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.util.UriBuilder;

import java.net.URI;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * REST client of the Tema 01 audit history (US-03 T2). It calls T01 through
 * the Gateway, forwarding the operator's token and the request correlation.
 * The Gateway derives the identity from the JWT: no identity headers here.
 */
@Service
@RequiredArgsConstructor
public class IdentityAuditClientImpl implements IdentityAuditClient {

    /** Path of the T01 audit read contract. */
    private static final String AUDIT_PATH = "/api/users/audit";

    /** Path of one T01 audit event. */
    private static final String AUDIT_BY_ID_PATH = AUDIT_PATH + "/{eventId}";

    /** Name of the audited resource filter. */
    private static final String PARAM_RESOURCE = "resource";

    /** Name of the actor filter. */
    private static final String PARAM_ACTOR_ID = "actorId";

    /** Name of the event type filter. */
    private static final String PARAM_EVENT_TYPE = "eventType";

    /** Name of the time range start filter. */
    private static final String PARAM_FROM = "from";

    /** Name of the time range end filter. */
    private static final String PARAM_TO = "to";

    /** Name of the page size parameter. */
    private static final String PARAM_LIMIT = "limit";

    /** Name of the offset parameter. */
    private static final String PARAM_OFFSET = "offset";

    /** Default page size agreed with T01. */
    private static final int DEFAULT_LIMIT = 50;

    /** Default offset of the first page. */
    private static final int DEFAULT_OFFSET = 0;

    /** Generic message when T01 rejects the call without a body. */
    private static final String DEFAULT_REJECTION_MESSAGE =
            "The identity service rejected the operation";

    /** Generic message when T01 fails internally. */
    private static final String DEFAULT_UPSTREAM_ERROR_MESSAGE =
            "The identity service answered with an error";

    /** Message when T01 answers 401/403 to the Backoffice call itself. */
    private static final String CALL_REJECTED_MESSAGE =
            "The identity service rejected the Backoffice request";

    /** Message when T01 does not expose the audit history route. */
    private static final String HISTORY_NOT_EXPOSED_MESSAGE =
            "The identity service does not expose the audit history";

    /** Message when T01 cannot be reached. */
    private static final String UNAVAILABLE_MESSAGE =
            "The identity service is not available";

    /** Logger of the calls to T01; never logs tokens or bodies. */
    private static final Logger LOG = LoggerFactory.getLogger(IdentityAuditClientImpl.class);

    /** HTTP client pointed at the platform Gateway. */
    private final RestClient identityRestClient;

    /**
     * Reads one page of the T01 audit history.
     * @param query filters and pagination of the query
     * @return page with items, total and next offset
     */
    @Override
    public AuditPageDto findAuditEvents(AuditQueryDto query) {
        AuditQueryDto effectiveQuery = query == null ? AuditQueryDto.builder().build() : query;
        return execute(() -> identityRestClient.get()
                .uri(uriBuilder -> buildAuditUri(uriBuilder, effectiveQuery))
                .headers(this::applyOutboundContext)
                .retrieve()
                .body(AuditPageDto.class), true);
    }

    /**
     * Reads the detail of one T01 audit event.
     * @param eventId identifier of the event
     * @return the requested audit record
     */
    @Override
    public AuditEntryDto findAuditEventById(String eventId) {
        if (!StringUtils.hasText(eventId)) {
            throw new IllegalArgumentException("The event identifier is required");
        }
        return execute(() -> identityRestClient.get()
                .uri(AUDIT_BY_ID_PATH, eventId)
                .headers(this::applyOutboundContext)
                .retrieve()
                .body(AuditEntryDto.class), false);
    }

    /**
     * Builds the query URI with the filters and the pagination.
     * @param uriBuilder URI builder relative to the Gateway
     * @param query already defaulted filters of the query
     * @return the final URI of the T01 call
     */
    private URI buildAuditUri(UriBuilder uriBuilder, AuditQueryDto query) {
        uriBuilder.path(AUDIT_PATH);
        addParam(uriBuilder, PARAM_RESOURCE, query.getResource());
        addParam(uriBuilder, PARAM_ACTOR_ID, query.getActorId());
        // One repeated parameter per type, the shape asked to T01 in C3-06.
        if (query.getEventType() != null) {
            query.getEventType().forEach(eventType -> addParam(uriBuilder, PARAM_EVENT_TYPE, eventType));
        }
        if (query.getFrom() != null) {
            uriBuilder.queryParam(PARAM_FROM, query.getFrom().toString());
        }
        if (query.getTo() != null) {
            uriBuilder.queryParam(PARAM_TO, query.getTo().toString());
        }
        uriBuilder.queryParam(PARAM_LIMIT, normalizeLimit(query.getLimit()));
        uriBuilder.queryParam(PARAM_OFFSET, normalizeOffset(query.getOffset()));
        return uriBuilder.build();
    }

    /**
     * Adds an optional filter only when it has content.
     * @param uriBuilder URI builder in progress
     * @param name name of the query parameter
     * @param value candidate value of the parameter
     */
    private void addParam(UriBuilder uriBuilder, String name, String value) {
        if (StringUtils.hasText(value)) {
            uriBuilder.queryParam(name, value);
        }
    }

    /**
     * Keeps the page size inside the range agreed with T01.
     * @param limit requested page size
     * @return page size inside the allowed range
     */
    private int normalizeLimit(Integer limit) {
        if (limit == null || limit < AuditQueryDto.MIN_LIMIT) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, AuditQueryDto.MAX_LIMIT);
    }

    /**
     * Discards negative or missing offsets.
     * @param offset requested offset
     * @return valid offset for the query
     */
    private int normalizeOffset(Integer offset) {
        if (offset == null || offset < DEFAULT_OFFSET) {
            return DEFAULT_OFFSET;
        }
        return offset;
    }

    /**
     * Forwards the operator's token and the correlation to the Gateway.
     * Identity headers are not propagated: the Gateway anti-spoofing drops
     * them and rebuilds them from the JWT.
     * @param headers headers of the outgoing call
     */
    private void applyOutboundContext(HttpHeaders headers) {
        String authorization = currentRequestHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(authorization)) {
            headers.set(HttpHeaders.AUTHORIZATION, authorization);
        }
        headers.set(GatewayAuthenticationFilter.HEADER_REQUEST_ID, currentRequestId());
        String traceparent = MDC.get(GatewayAuthenticationFilter.MDC_TRACEPARENT);
        if (StringUtils.hasText(traceparent)) {
            headers.set(GatewayAuthenticationFilter.HEADER_TRACEPARENT, traceparent);
        }
    }

    /**
     * Reads a header of the current request without keeping it.
     * @param name name of the header
     * @return the received value, or null without request or header
     */
    private String currentRequestHeader(String name) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            return request.getHeader(name);
        }
        return null;
    }

    /**
     * Returns the current correlation or creates a new one.
     * @return correlation identifier of the outgoing call
     */
    private String currentRequestId() {
        String requestId = MDC.get(GatewayAuthenticationFilter.MDC_REQUEST_ID);
        return StringUtils.hasText(requestId) ? requestId : UUID.randomUUID().toString();
    }

    /**
     * Runs the call translating the upstream failures.
     * @param call HTTP invocation to run
     * @param collectionQuery true when the call lists a collection
     * @param <T> type of the expected response
     * @return the body returned by T01
     */
    private <T> T execute(Supplier<T> call, boolean collectionQuery) {
        try {
            return call.get();
        } catch (RestClientResponseException upstreamError) {
            throw translate(upstreamError, collectionQuery);
        } catch (ResourceAccessException transportError) {
            throw new IdentityServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    UNAVAILABLE_MESSAGE, transportError);
        } catch (RestClientException unexpectedError) {
            throw new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                    DEFAULT_UPSTREAM_ERROR_MESSAGE, unexpectedError);
        }
    }

    /**
     * Translates the upstream error keeping its meaning for our client.
     * @param upstreamError error response returned by T01
     * @param collectionQuery true when the call lists a collection
     * @return own exception with the right HTTP status
     */
    private IdentityServiceException translate(RestClientResponseException upstreamError,
                                               boolean collectionQuery) {
        HttpStatusCode status = upstreamError.getStatusCode();
        if (status.value() == HttpStatus.UNAUTHORIZED.value()
                || status.value() == HttpStatus.FORBIDDEN.value()) {
            // A 401/403 from T01 rejects the Backoffice call, not the person's
            // session: answering 401 would make the SPA log the ADMIN out.
            LOG.warn("T01 rejected the audit call with status {}", status.value());
            return new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                    CALL_REJECTED_MESSAGE, upstreamError);
        }
        if (collectionQuery && status.value() == HttpStatus.NOT_FOUND.value()) {
            // A collection always exists: a 404 means T01 does not route the
            // history, not that our /audit resource is missing.
            LOG.warn("T01 does not expose the audit history (status 404)");
            return new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                    HISTORY_NOT_EXPOSED_MESSAGE, upstreamError);
        }
        if (status.is4xxClientError()) {
            String businessMessage = upstreamMessage(upstreamError);
            String reason = businessMessage == null ? DEFAULT_REJECTION_MESSAGE : businessMessage;
            return new IdentityServiceException(status, reason, upstreamError);
        }
        return new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                DEFAULT_UPSTREAM_ERROR_MESSAGE, upstreamError);
    }

    /**
     * Reads the business message from an ErrorApi or a problem+json body.
     * @param upstreamError error response returned by T01
     * @return the received message, or null when there is none
     */
    private String upstreamMessage(RestClientResponseException upstreamError) {
        try {
            UpstreamErrorDto body = upstreamError.getResponseBodyAs(UpstreamErrorDto.class);
            if (body == null) {
                return null;
            }
            if (StringUtils.hasText(body.getMessage())) {
                return body.getMessage();
            }
            return StringUtils.hasText(body.getDetail()) ? body.getDetail() : null;
        } catch (RestClientException | IllegalStateException conversionError) {
            return null;
        }
    }
}
