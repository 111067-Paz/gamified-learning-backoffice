package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.notices.ManualNoticeResultDto;

/**
 * Sends a manual pedagogical notice to one student idempotently (S3-31).
 */
public interface ManualNoticeService {

    /**
     * Registers and emits a manual notice.
     * @param request student, course and reason
     * @param idempotencyKey client key for idempotency
     * @param actorId user who requests the notice
     * @return the stored notice result
     */
    ManualNoticeResultDto notify(ManualNoticeRequestDto request, String idempotencyKey, String actorId);
}
