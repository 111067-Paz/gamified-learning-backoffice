package ar.edu.utn.frc.tup.p4.reporting.dtos.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Map;

/**
 * Payload of {@code CHALLENGE_COMPLETED} (challenges.results, T03). Source:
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
        String intentoId,
        String desafioId,
        String studentId,
        String courseId,
        String resultado,
        Integer tiempoResolucionSegundos,
        Integer intentosRealizados,
        Boolean usoTutorIa,
        Integer cantidadConsultasIa,
        Integer xpGanada,
        Map<String, Object> parametrosAplicados
) {
}
