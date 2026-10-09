package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditEntryDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditPageDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.identity.AuditQueryDto;

/**
 * Lectura del historial de auditoria delegado en el Tema 01.
 * El Backoffice no persiste auditoria: la emite por Kafka y la consulta
 * por REST a traves del Gateway.
 * Not wired to GET /audit since FX-03: T01 exposes GET /api/users/admin/audit
 * (its own records, ADMIN session only), not this contract. Kept for a second
 * stage, once T01 offers a service scope to read the audit.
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
