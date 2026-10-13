package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterHistoryResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;

import java.util.List;

/**
 * Use case port for the global parameters registry (HU01).
 * Consumed by the REST layer and implemented in {@code services/impl}.
 */
public interface GlobalParameterService {

    /**
     * Returns the current catalog of parameters.
     *
     * @return the current value and version of every parameter, never null
     */
    List<ParameterResponseDto> findAll();

    /**
     * Returns the current value and version of one parameter.
     *
     * @param key parameter identifier, e.g. "PAR-01"
     * @return the current state of the parameter
     * @throws java.util.NoSuchElementException if the key is not in the registry
     */
    ParameterResponseDto findByKey(String key);

    // Throws ParameterNotFoundException for an unknown key and
    // InvalidParameterValueException when the value breaks its rule. Replaying
    // the same idempotency key returns the previous result, no new version.
    // The change reason is optional: an omitted or blank reason is persisted
    // as an empty string, never as null (the history column is NOT NULL, V7).
    /**
     * Applies a change going forward, creating a new version of the parameter.
     * @param key parameter identifier, e.g. "PAR-01"
     * @param request new value and optional reason for the change
     * @param idempotencyKey client generated key that deduplicates retries
     * @param actorId user who requests the change (X-User-Id)
     * @return the resulting value and version
     * @throws ParameterNotFoundException if the key is not registered
     * @throws InvalidParameterValueException if the value breaks its rule
     */
    ParameterResponseDto update(String key, UpdateParameterRequestDto request, String idempotencyKey,
                                String actorId);

    /**
     * Returns the historical version log for a given parameter key.
     *
     * @param key parameter identifier, e.g. "PAR-13"
     * @return list of historical versions, ordered from newest to oldest
     */
    List<ParameterHistoryResponseDto> findHistoryByKey(String key);
}
