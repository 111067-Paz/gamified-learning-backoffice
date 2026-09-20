package ar.edu.utn.frc.tup.p4.administration.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Entidad JPA que representa una clave de idempotencia usada para deduplicar
 * reintentos del endpoint PUT de parametros (US-01 T12).
 * Almacenada en el esquema logico administration.
 */
@Entity
@Table(name = "idempotency_key", schema = "administration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IdempotencyKey {

    /**
     * Longitud maxima del header Idempotency-Key aceptada (se recomienda UUID v4).
     */
    public static final int ID_MAX_LENGTH = 200;

    /**
     * Longitud maxima del identificador del parametro (ej: PAR-01),
     * igual que en GlobalParameter.
     */
    public static final int PARAM_KEY_MAX_LENGTH = 50;

    /**
     * Valor del header Idempotency-Key enviado por el cliente (se recomienda UUID v4).
     */
    @Id
    @Column(name = "id", nullable = false, updatable = false, length = ID_MAX_LENGTH)
    private String id;

    /**
     * Identificador del parametro sobre el que se aplico el cambio (ej: PAR-01).
     */
    @Column(name = "param_key", nullable = false, length = PARAM_KEY_MAX_LENGTH)
    private String paramKey;

    /**
     * Respuesta ya generada (serializada como JSON), devuelta tal cual
     * ante un reenvio de la misma clave.
     */
    @Column(name = "response_body", nullable = false, columnDefinition = "TEXT")
    private String responseBody;

    /**
     * Momento en que se registro la clave. Usado para calcular el vencimiento (TTL).
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
