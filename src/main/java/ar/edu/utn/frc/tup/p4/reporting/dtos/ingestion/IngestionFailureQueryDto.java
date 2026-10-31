package ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.OffsetDateTime;

/**
 * Filters and page of the ingestion failures, as query parameters (camelCase
 * on the wire, like every query parameter). Newest failure first.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IngestionFailureQueryDto {

    /** Largest page. */
    public static final int MAX_SIZE = 100;

    /** Page size when omitted. */
    public static final int DEFAULT_SIZE = 20;

    /** Team to filter by; every team when omitted. */
    @JsonProperty("source_team")
    @Schema(description = "Tema a filtrar", example = "T03")
    private String sourceTeam;

    /** Status to filter by; both when omitted. */
    @Schema(description = "FAILED o RECOVERED")
    private IngestionFailureStatus status;

    /** Stage to filter by; every stage when omitted. */
    @Schema(description = "ENVELOPE, PAYLOAD o PROCESSING")
    private IngestionFailureStage stage;

    /** Exact eventType to filter by. */
    @JsonProperty("event_type")
    @Schema(description = "eventType exacto", example = "CHALLENGE_COMPLETED")
    private String eventType;

    /** Text searched in the eventId, the record key and the detail, ignoring case. */
    @Schema(description = "Texto a buscar en eventId, clave y detalle")
    private String q;

    /** Start of the period, inclusive; to minus 24 hours when omitted. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    @Schema(description = "Inicio del periodo, inclusive (ISO-8601)")
    private OffsetDateTime from;

    /** End of the period, exclusive; now when omitted. */
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    @Schema(description = "Fin del periodo, exclusivo (ISO-8601)")
    private OffsetDateTime to;

    /** Zero-based page index. */
    @Min(0)
    @Builder.Default
    @Schema(defaultValue = "0")
    private Integer page = 0;

    /** Items per page. */
    @Min(1)
    @Max(MAX_SIZE)
    @Builder.Default
    @Schema(description = "Elementos por pagina (1 a 100)", defaultValue = "20")
    private Integer size = DEFAULT_SIZE;
}
