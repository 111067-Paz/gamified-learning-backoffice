package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.audit.AdministrativeAuditEventDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.settings.SystemSettingResponseDto;
import ar.edu.utn.frc.tup.p4.administration.entities.SystemSetting;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.repositories.SystemSettingRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.ReportLimits;
import ar.edu.utn.frc.tup.p4.administration.services.SystemSettingService;
import ar.edu.utn.frc.tup.p4.administration.services.audit.AuditActions;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * System settings SYS-01..05 (HU19, S3-10): lists them, saves a new value
 * checked by {@link SystemSettingRules} and audits the change on
 * identity.audit.events through the transactional outbox.
 */
@Service
@RequiredArgsConstructor
public class SystemSettingServiceImpl implements SystemSettingService {

    /** Audit target of a system setting change. */
    static final String AUDIT_TARGET = "SystemSetting";

    /** Role of the actor: only ADMIN can change a setting. */
    private static final String ACTOR_ROLE = "ADMIN";

    /** Snapshot key of a text value in the audit event. */
    private static final String SNAPSHOT_VALUE = "value";

    /** Type of a JSON object value. */
    private static final TypeReference<Map<String, Object>> JSON_OBJECT = new TypeReference<>() {
    };

    /** Settings repository. */
    private final SystemSettingRepository systemSettingRepository;

    /** Publisher of the cross-team audit event. */
    private final AdministrativeAuditPublisher administrativeAuditPublisher;

    /** Reads the JSON values stored as text. */
    private final ObjectMapper objectMapper;

    /**
     * Lists every system setting in key order.
     *
     * @return the current value and version of each setting, never null
     */
    @Override
    @Transactional(readOnly = true)
    public List<SystemSettingResponseDto> findAll() {
        return systemSettingRepository.findAllByOrderBySettingKeyAsc().stream()
                .map(this::toDto)
                .toList();
    }

    /**
     * Saves a value checked by its rule and audits it; a repeat is a no-op.
     *
     * @param key setting key, e.g. SYS-03
     * @param value new value as it arrived on the wire
     * @param actorId identifier of the acting user
     * @return the setting with its current version
     */
    @Override
    @Transactional
    public SystemSettingResponseDto update(String key, Object value, String actorId) {
        SystemSetting setting = systemSettingRepository.findById(key)
                .orElseThrow(() -> new ParameterNotFoundException(key));
        String stored = SystemSettingRules.toStoredValue(key, value);
        if (stored.equals(setting.getValue())) {
            // Same value: no new version and nothing to audit, so a repeated save is harmless.
            return toDto(setting);
        }

        Object previousValue = readValue(setting);
        setting.setValue(stored);
        setting.setUpdatedBy(actorId);
        setting.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        SystemSetting saved = systemSettingRepository.saveAndFlush(setting);

        publishAuditEvent(saved, previousValue, actorId);
        return toDto(saved);
    }

    /**
     * Reads SYS-05, falling back to {@link ReportLimits#DEFAULTS}
     * when it is missing or invalid.
     *
     * @return the current report day limits
     */
    @Override
    @Transactional(readOnly = true)
    public ReportLimits findReportLimits() {
        Optional<Object> stored = systemSettingRepository.findById(SystemSettingRules.REPORT_LIMITS)
                .map(this::readValue);
        if (stored.isEmpty() || !(stored.get() instanceof Map<?, ?> limits)) {
            return ReportLimits.DEFAULTS;
        }
        try {
            SystemSettingRules.toStoredValue(SystemSettingRules.REPORT_LIMITS, limits);
        } catch (InvalidParameterValueException ex) {
            return ReportLimits.DEFAULTS;
        }
        return new ReportLimits(
                days(limits, SystemSettingRules.MIN_DAYS),
                days(limits, SystemSettingRules.DEFAULT_DAYS),
                days(limits, SystemSettingRules.MAX_DAYS));
    }

    private SystemSettingResponseDto toDto(SystemSetting setting) {
        return SystemSettingResponseDto.builder()
                .key(setting.getSettingKey())
                .value(readValue(setting))
                .version(setting.getVersion())
                .build();
    }

    /**
     * Answers the value as it travels: the text itself, or the object a JSON
     * value holds. A JSON value that cannot be read travels as its raw text.
     *
     * @param setting the stored setting
     * @return the value as it travels on the wire
     */
    private Object readValue(SystemSetting setting) {
        if (!SystemSetting.TYPE_JSON.equals(setting.getValueType())) {
            return setting.getValue();
        }
        try {
            return objectMapper.readValue(setting.getValue(), JSON_OBJECT);
        } catch (JsonProcessingException ex) {
            return setting.getValue();
        }
    }

    private void publishAuditEvent(SystemSetting saved, Object previousValue, String actorId) {
        AdministrativeAuditEventDto event = AdministrativeAuditEventDto.builder()
                .action(AuditActions.SYSTEM_SETTING_CHANGED)
                .target(AUDIT_TARGET)
                .targetKey(saved.getSettingKey())
                .oldValue(toSnapshot(previousValue))
                .newValue(toSnapshot(readValue(saved)))
                .actorId(actorId)
                .actorRole(ACTOR_ROLE)
                .build();
        administrativeAuditPublisher.publish(event);
    }

    private static Map<String, Object> toSnapshot(Object value) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        if (value instanceof Map<?, ?> map) {
            map.forEach((field, fieldValue) -> snapshot.put(String.valueOf(field), fieldValue));
        } else {
            snapshot.put(SNAPSHOT_VALUE, value);
        }
        return snapshot;
    }

    private static int days(Map<?, ?> limits, String field) {
        return ((Number) limits.get(field)).intValue();
    }
}
