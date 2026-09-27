package ar.edu.utn.frc.tup.p4.administration.dtos.identity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Error body returned by T01: an ErrorApi carries message and an RFC 9457
 * problem+json carries detail. Unknown fields are ignored so both parse.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class UpstreamErrorDto {

    /** Business message of an ErrorApi body. */
    private String message;

    /** Human readable detail of a problem+json body. */
    private String detail;
}
