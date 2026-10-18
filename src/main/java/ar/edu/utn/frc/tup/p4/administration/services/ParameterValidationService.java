package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;

/**
 * Service for dynamically validating parameter values using polymorphic strategies (SL-02).
 * Replaces hardcoded switch statements in Java with strategy-based dispatch.
 */
public interface ParameterValidationService {

    /**
     * Validates a candidate value against a parameter definition's type and rules without throwing exceptions.
     *
     * @param definition parameter definition containing metadata and validation rules
     * @param value candidate value to validate
     * @return validation result containing boolean valid flag and error details
     */
    ValidationResult validate(ParameterDefinition definition, Object value);

    /**
     * Validates a candidate value by looking up the parameter definition by its key without throwing validation exceptions.
     *
     * @param paramKey parameter identifier
     * @param value candidate value to validate
     * @return validation result containing boolean valid flag and error details
     * @throws ParameterNotFoundException if the definition does not exist
     */
    ValidationResult validate(String paramKey, Object value);

    /**
     * Validates a candidate value against a parameter definition, throwing an exception if invalid.
     * Used by administrative write endpoints (POST/PUT).
     *
     * @param definition parameter definition containing metadata and validation rules
     * @param value candidate value to validate
     * @throws InvalidParameterValueException if the value is malformed (400)
     * @throws BusinessRuleViolationException if a business rule fails (422)
     */
    void validateOrThrow(ParameterDefinition definition, Object value);

    /**
     * Looks the definition up by key, then validates and throws if invalid.
     *
     * @param paramKey parameter identifier
     * @param value candidate value to validate
     * @throws ParameterNotFoundException if the definition does not exist
     * @throws InvalidParameterValueException if the value is malformed (400)
     * @throws BusinessRuleViolationException if a business rule fails (422)
     */
    void validateOrThrow(String paramKey, Object value);
}

