package ar.edu.utn.frc.tup.p4.configs;

import ar.edu.utn.frc.tup.p4.common.ErrorApi;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Translates the Spring Security rejections into the ErrorApi DTO.
 * GlobalExceptionHandler cannot reach them: they happen in the filter
 * chain, before the DispatcherServlet takes part.
 */
@RequiredArgsConstructor
public final class ErrorApiSecurityHandler
        implements AuthenticationEntryPoint, AccessDeniedHandler {

    /** Message returned when the edge does not recognize an identity. */
    private static final String UNAUTHORIZED_MESSAGE =
            "Missing or invalid credentials";

    /** Message returned when the identity lacks permissions. */
    private static final String FORBIDDEN_MESSAGE =
            "Access denied: insufficient permissions";

    /** Logger of the security error handler. */
    private static final Logger LOG =
            LoggerFactory.getLogger(ErrorApiSecurityHandler.class);

    /** Serializer used to write the ErrorApi body. */
    private final ObjectMapper objectMapper;

    /**
     * Answers 401 when the request carries no valid identity.
     * @param request rejected HTTP request
     * @param response HTTP response to fill
     * @param authException cause of the rejection
     */
    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        LOG.warn("Request without a valid Gateway identity");
        write(response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_MESSAGE);
    }

    /**
     * Answers 403 when the identity is not enough for the resource.
     * @param request rejected HTTP request
     * @param response HTTP response to fill
     * @param accessDeniedException cause of the rejection
     */
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        LOG.warn("Access denied by local authorization");
        write(response, HttpStatus.FORBIDDEN, FORBIDDEN_MESSAGE);
    }

    /**
     * Writes the ErrorApi body with the given HTTP status.
     * @param response HTTP response to fill
     * @param status HTTP status to return
     * @param message readable description of the rejection
     */
    private void write(HttpServletResponse response, HttpStatus status, String message)
            throws IOException {
        ErrorApi body = ErrorApi.builder()
                .timestamp(LocalDateTime.now().format(DateTimeFormatter.ISO_DATE_TIME))
                .status(status.value())
                .error(status.getReasonPhrase())
                .message(message)
                .build();
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
