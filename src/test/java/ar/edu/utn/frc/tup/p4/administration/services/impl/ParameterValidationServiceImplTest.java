package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("ParameterValidationServiceImpl Tests")
class ParameterValidationServiceImplTest {

    @Mock
    private ParameterValidationStrategy strategy;

    @Mock
    private ParameterDefinitionRepository repository;

    private ParameterValidationServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ParameterValidationServiceImpl(List.of(strategy), repository);
    }

    @Test
    @DisplayName("validate(definition, value) should delegate to matching strategy")
    void validate_matchingStrategy_delegates() {
        // GIVEN
        ParameterDefinition definition = ParameterDefinition.builder()
                .paramKey("test.param")
                .valueType("INTEGER")
                .validationRules(null)
                .build();

        when(strategy.supports("INTEGER")).thenReturn(true);

        // WHEN
        service.validate(definition, 100);

        // THEN
        verify(strategy).validate(eq("test.param"), eq(100), any());
    }

    @Test
    @DisplayName("validate(definition, value) should throw IllegalStateException when no strategy matches")
    void validate_unsupportedValueType_throwsException() {
        // GIVEN
        ParameterDefinition definition = ParameterDefinition.builder()
                .paramKey("test.param")
                .valueType("UNKNOWN_TYPE")
                .build();

        when(strategy.supports("UNKNOWN_TYPE")).thenReturn(false);

        // WHEN
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> service.validate(definition, 100)
        );

        // THEN
        assertEquals("No validation strategy found for value type: UNKNOWN_TYPE", ex.getMessage());
    }

    @Test
    @DisplayName("validate(definition, value) should throw IllegalArgumentException when definition is null")
    void validate_nullDefinition_throwsException() {
        // GIVEN / WHEN
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.validate((ParameterDefinition) null, 100)
        );

        // THEN
        assertEquals("Parameter definition cannot be null", ex.getMessage());
    }

    @Test
    @DisplayName("validate(key, value) should find definition in repository and validate")
    void validateByKey_existingDefinition_validates() {
        // GIVEN
        String key = "test.key";
        ParameterDefinition definition = ParameterDefinition.builder()
                .paramKey(key)
                .valueType("INTEGER")
                .build();

        when(repository.findById(key)).thenReturn(Optional.of(definition));
        when(strategy.supports("INTEGER")).thenReturn(true);

        // WHEN
        service.validate(key, 50);

        // THEN
        verify(strategy).validate(eq(key), eq(50), any());
    }

    @Test
    @DisplayName("validate(key, value) should throw ParameterNotFoundException when definition missing")
    void validateByKey_nonExistentDefinition_throwsException() {
        // GIVEN
        String key = "missing.key";
        when(repository.findById(key)).thenReturn(Optional.empty());

        // WHEN
        ParameterNotFoundException ex = assertThrows(
                ParameterNotFoundException.class,
                () -> service.validate(key, 50)
        );

        // THEN
        assertEquals("Parameter definition not found for key: missing.key", ex.getMessage());
    }
}
