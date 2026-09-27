package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;

/**
 * Lectura del historial de auditoria delegado en el Tema 01.
 * El Backoffice no persiste auditoria: la emite por Kafka y la consulta
 * por REST a traves del Gateway.
 */
public interface IdentityAuditClient {

    /**
     * Consulta una pagina del historial de auditoria de T01.
     * @param query filtros y paginacion de la consulta
     * @return pagina con items, total y offset siguiente
     */
    AuditPageDto findAuditEvents(AuditQueryDto query);

    /**
     * Consulta el detalle de un evento de auditoria de T01.
     * @param eventId identificador del evento a recuperar
     * @return el registro de auditoria solicitado
     */
    AuditEntryDto findAuditEventById(String eventId);
}
