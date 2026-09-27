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
 * Cliente REST del historial de auditoria del Tema 01 (US-03 T2).
 * Llama a T01 a traves del Gateway reenviando el token del operador y
 * la correlacion de la peticion en curso. El Gateway deriva la identidad
 * del JWT: este cliente no propaga headers de identidad.
 */
@Service
@RequiredArgsConstructor
public class IdentityAuditClientImpl implements IdentityAuditClient {

    /** Ruta del contrato de lectura de auditoria de T01. */
    private static final String AUDIT_PATH = "/api/users/audit";

    /** Ruta del detalle de un evento de auditoria de T01. */
    private static final String AUDIT_BY_ID_PATH = AUDIT_PATH + "/{eventId}";

    /** Nombre del filtro por recurso auditado. */
    private static final String PARAM_RESOURCE = "resource";

    /** Nombre del filtro por actor. */
    private static final String PARAM_ACTOR_ID = "actorId";

    /** Nombre del filtro por tipo de evento. */
    private static final String PARAM_EVENT_TYPE = "eventType";

    /** Nombre del filtro de inicio del rango temporal. */
    private static final String PARAM_FROM = "from";

    /** Nombre del filtro de fin del rango temporal. */
    private static final String PARAM_TO = "to";

    /** Nombre del parametro de tamanio de pagina. */
    private static final String PARAM_LIMIT = "limit";

    /** Nombre del parametro de desplazamiento. */
    private static final String PARAM_OFFSET = "offset";

    /** Tamanio de pagina por defecto acordado con T01. */
    private static final int DEFAULT_LIMIT = 50;

    /** Tamanio de pagina maximo acordado con T01. */
    private static final int MAX_LIMIT = 100;

    /** Tamanio de pagina minimo aceptado. */
    private static final int MIN_LIMIT = 1;

    /** Desplazamiento inicial por defecto. */
    private static final int DEFAULT_OFFSET = 0;

    /** Mensaje generico ante un rechazo de T01 sin cuerpo. */
    private static final String DEFAULT_REJECTION_MESSAGE =
            "El servicio de identidad rechazo la operacion";

    /** Mensaje generico ante un fallo interno de T01. */
    private static final String DEFAULT_UPSTREAM_ERROR_MESSAGE =
            "El servicio de identidad respondio con un error";

    /** Message when T01 answers 401/403 to the Backoffice call itself. */
    private static final String CALL_REJECTED_MESSAGE =
            "El servicio de identidad rechazo la solicitud del Backoffice";

    /** Logger of the calls to T01; never logs tokens or bodies. */
    private static final Logger LOG = LoggerFactory.getLogger(IdentityAuditClientImpl.class);

    /** Cliente HTTP apuntado al Gateway de plataforma. */
    private final RestClient identityRestClient;

    /**
     * Consulta una pagina del historial de auditoria de T01.
     * @param query filtros y paginacion de la consulta
     * @return pagina con items, total y offset siguiente
     */
    @Override
    public AuditPageDto findAuditEvents(AuditQueryDto query) {
        AuditQueryDto effectiveQuery = query == null ? AuditQueryDto.builder().build() : query;
        return execute(() -> identityRestClient.get()
                .uri(uriBuilder -> buildAuditUri(uriBuilder, effectiveQuery))
                .headers(this::applyOutboundContext)
                .retrieve()
                .body(AuditPageDto.class));
    }

    /**
     * Consulta el detalle de un evento de auditoria de T01.
     * @param eventId identificador del evento a recuperar
     * @return el registro de auditoria solicitado
     */
    @Override
    public AuditEntryDto findAuditEventById(String eventId) {
        if (!StringUtils.hasText(eventId)) {
            throw new IllegalArgumentException("El identificador del evento es obligatorio");
        }
        return execute(() -> identityRestClient.get()
                .uri(AUDIT_BY_ID_PATH, eventId)
                .headers(this::applyOutboundContext)
                .retrieve()
                .body(AuditEntryDto.class));
    }

    /**
     * Arma la URI de consulta con los filtros y la paginacion.
     * @param uriBuilder constructor de URI relativo al Gateway
     * @param query filtros ya normalizados de la consulta
     * @return la URI final de la llamada a T01
     */
    private URI buildAuditUri(UriBuilder uriBuilder, AuditQueryDto query) {
        uriBuilder.path(AUDIT_PATH);
        addParam(uriBuilder, PARAM_RESOURCE, query.getResource());
        addParam(uriBuilder, PARAM_ACTOR_ID, query.getActorId());
        addParam(uriBuilder, PARAM_EVENT_TYPE, query.getEventType());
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
     * Agrega un filtro opcional solo si tiene contenido.
     * @param uriBuilder constructor de URI en construccion
     * @param name nombre del parametro de consulta
     * @param value valor candidato del parametro
     */
    private void addParam(UriBuilder uriBuilder, String name, String value) {
        if (StringUtils.hasText(value)) {
            uriBuilder.queryParam(name, value);
        }
    }

    /**
     * Acota el tamanio de pagina al rango acordado con T01.
     * @param limit tamanio de pagina solicitado
     * @return tamanio de pagina dentro del rango permitido
     */
    private int normalizeLimit(Integer limit) {
        if (limit == null || limit < MIN_LIMIT) {
            return DEFAULT_LIMIT;
        }
        return Math.min(limit, MAX_LIMIT);
    }

    /**
     * Descarta desplazamientos negativos o ausentes.
     * @param offset desplazamiento solicitado
     * @return desplazamiento valido para la consulta
     */
    private int normalizeOffset(Integer offset) {
        if (offset == null || offset < DEFAULT_OFFSET) {
            return DEFAULT_OFFSET;
        }
        return offset;
    }

    /**
     * Reenvia el token del operador y la correlacion al Gateway.
     * No propaga headers de identidad: el anti-spoofing del Gateway los
     * descarta y los regenera a partir del JWT.
     * @param headers cabeceras de la llamada saliente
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
     * Lee un header del request en curso sin retenerlo en memoria.
     * @param name nombre del header a recuperar
     * @return el valor recibido o null si no hay request o no viene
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
     * Recupera la correlacion vigente o genera una nueva.
     * @return identificador de correlacion para la llamada saliente
     */
    private String currentRequestId() {
        String requestId = MDC.get(GatewayAuthenticationFilter.MDC_REQUEST_ID);
        return StringUtils.hasText(requestId) ? requestId : UUID.randomUUID().toString();
    }

    /**
     * Ejecuta la llamada traduciendo los fallos del upstream.
     * @param call invocacion HTTP a ejecutar
     * @param <T> tipo de la respuesta esperada
     * @return el cuerpo devuelto por T01
     */
    private <T> T execute(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException upstreamError) {
            throw translate(upstreamError);
        } catch (ResourceAccessException transportError) {
            throw new IdentityServiceException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El servicio de identidad no esta disponible", transportError);
        } catch (RestClientException unexpectedError) {
            throw new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                    DEFAULT_UPSTREAM_ERROR_MESSAGE, unexpectedError);
        }
    }

    /**
     * Traduce el error del upstream conservando su semantica.
     * @param upstreamError respuesta de error devuelta por T01
     * @return excepcion propia con el estado HTTP adecuado
     */
    private IdentityServiceException translate(RestClientResponseException upstreamError) {
        HttpStatusCode status = upstreamError.getStatusCode();
        if (status.value() == HttpStatus.UNAUTHORIZED.value()
                || status.value() == HttpStatus.FORBIDDEN.value()) {
            // A 401/403 from T01 rejects the Backoffice call, not the person's
            // session: answering 401 would make the SPA log the ADMIN out.
            LOG.warn("T01 rejected the audit call with status {}", status.value());
            return new IdentityServiceException(HttpStatus.BAD_GATEWAY,
                    CALL_REJECTED_MESSAGE, upstreamError);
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
     * @param upstreamError respuesta de error devuelta por T01
     * @return el mensaje recibido o null si no vino informado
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
