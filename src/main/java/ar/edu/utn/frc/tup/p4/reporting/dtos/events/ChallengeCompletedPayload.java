package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Map;

/**
 * Payload of {@code CHALLENGE_COMPLETED} (challenges.events, T03). Source:
 * {@code CONTRATOS_JSON.md} §3.1.
 *
 * @param intentoId attempt id
 * @param desafioId challenge id
 * @param studentId student id
 * @param courseId course id
 * @param resultado outcome (e.g. "APROBADO")
 * @param tiempoResolucionSegundos time to resolve, in seconds
 * @param intentosRealizados attempts made so far
 * @param usoTutorIa whether the AI tutor was used
 * @param cantidadConsultasIa AI tutor queries made
 * @param xpGanada XP awarded
 * @param parametrosAplicados snapshot of the parameters frozen at open time;
 *     kept generic, only needed to persist the event later
 */
@SuppressWarnings("PMD.CommentSize")
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChallengeCompletedPayload(
        @JsonProperty("intento_id")
        String intentoId,
        @JsonProperty("desafio_id")
        String desafioId,
        @JsonProperty("student_id")
        String studentId,
        @JsonProperty("course_id")
        String courseId,
        @JsonProperty("resultado")
        String resultado,
        @JsonProperty("tiempo_resolucion_segundos")
        Integer tiempoResolucionSegundos,
        @JsonProperty("intentos_realizados")
        Integer intentosRealizados,
        @JsonProperty("uso_tutor_ia")
        Boolean usoTutorIa,
        @JsonProperty("cantidad_consultas_ia")
        Integer cantidadConsultasIa,
        @JsonProperty("xp_ganada")
        Integer xpGanada,
        @JsonProperty("parametros_aplicados")
        Map<String, Object> parametrosAplicados
) {
}
