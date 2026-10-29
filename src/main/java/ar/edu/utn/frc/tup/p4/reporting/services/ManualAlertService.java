package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertRequestDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.alerts.ManualAlertResponseDto;

import java.util.List;

/**
 * Manual alerts a teacher or ADMIN sends to students of one course (#11865, HU23).
 */
public interface ManualAlertService {

    /**
     * Stores the alert and its notices in one transaction. The key is unique
     * per author: the same request replays, another request is a 409.
     * @param request course, title, message and recipients
     * @param idempotencyKey client key of the request
     * @return the stored alert with its replayed flag
     */
    ManualAlertResponseDto create(ManualAlertRequestDto request, String idempotencyKey);

    /**
     * Lists manual alerts newest first: one course, or all for an ADMIN.
     *
     * @param courseId course to list, or null for the platform (ADMIN only)
     * @return the alerts, never null
     */
    List<ManualAlertResponseDto> list(String courseId);
}
