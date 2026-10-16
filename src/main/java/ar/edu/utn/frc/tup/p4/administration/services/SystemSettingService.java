package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.settings.SystemSettingResponseDto;

import java.util.List;

/**
 * Use case port of the system settings SYS-01..05 (HU19).
 */
public interface SystemSettingService {

    /**
     * Lists every system setting in key order.
     *
     * @return the current value and version of each setting, never null
     */
    List<SystemSettingResponseDto> findAll();

    /**
     * Saves a new value for one setting and audits the change on identity.audit.events.
     * An unknown key answers 404 (ParameterNotFoundException) and a value that
     * breaks the rule of its key answers 400 (InvalidParameterValueException).
     *
     * @param key setting key, e.g. SYS-03
     * @param value new value as it arrived on the wire
     * @param actorId identifier of the acting user, injected by the gateway
     * @return the setting with its new version
     */
    SystemSettingResponseDto update(String key, Object value, String actorId);

    /**
     * Reads the report day limits (SYS-05). Falls back to {@link ReportLimits#DEFAULTS}
     * when the setting is missing or cannot be read, so a report never fails over it.
     *
     * @return the current limits
     */
    ReportLimits findReportLimits();
}
