package ar.edu.utn.frc.tup.p4.administration.exceptions;

import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeErrorCode;
import ar.edu.utn.frc.tup.p4.common.exceptions.BackofficeException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

import java.io.Serial;
import java.util.Map;

/**
 * Exception thrown when communicating with Identity service (Tema 01).
 */
public class IdentityServiceException extends BackofficeException {

    /** Serialization version UID. */
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates an IdentityServiceException resolving appropriate error code.
     *
     * @param status HTTP status code to propagate
     * @param reason human-readable failure reason
     * @param cause underlying root cause
     */
    public IdentityServiceException(HttpStatusCode status, String reason, Throwable cause) {
        super(resolveStatus(status), resolveCode(status), Map.of("dependency", "identity"), reason, cause);
    }

    private static HttpStatus resolveStatus(HttpStatusCode status) {
        if (status == null) {
            return HttpStatus.BAD_GATEWAY;
        }
        HttpStatus resolved = HttpStatus.resolve(status.value());
        return resolved != null ? resolved : HttpStatus.BAD_GATEWAY;
    }

    private static BackofficeErrorCode resolveCode(HttpStatusCode status) {
        if (status == null) {
            return BackofficeErrorCode.BAD_GATEWAY;
        }
        if (status.is5xxServerError()) {
            return BackofficeErrorCode.BAD_GATEWAY;
        }
        return BackofficeErrorCode.BACKOFFICE_IDENTITY_REJECTED;
    }
}
