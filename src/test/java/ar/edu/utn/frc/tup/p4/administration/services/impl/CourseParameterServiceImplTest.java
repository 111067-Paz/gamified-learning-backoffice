package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationError;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterValidationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("CourseParameterServiceImpl Tests")
class CourseParameterServiceImplTest {

    private static final String KEY = "PAR-12";
    private static final String SYSTEM_KEY = "PAR-06";

    @Mock
    private ParameterDefinitionRepository parameterDefinitionRepository;

    @Mock
    private GlobalParameterRepository globalParameterRepository;

    @Mock
    private GlobalParameterMapper parameterMapper;

    @Mock
    private ParameterValidationService parameterValidationService;

    @InjectMocks
    private CourseParameterServiceImpl service;

    private ParameterDefinition definition(String key, String type) {
        return ParameterDefinition.builder()
                .paramKey(key)
                .parameterType(type)
                .valueType("INTEGER")
                .validationRules(Map.of("min", 1, "max", 10))
                .build();
    }

    private GlobalParameter global(String key, int version) {
        return GlobalParameter.builder().paramKey(key).version(version).build();
    }

    @Test
    @DisplayName("getCourseDefaults returns COURSE parameters with type and constraints")
    void getCourseDefaults_courseDefinitions_returnsMappedWithConstraints() {
        // GIVEN
        ParameterDefinition def = definition(KEY, "COURSE");
        GlobalParameter global = global(KEY, 4);
        when(parameterDefinitionRepository.findByParameterType("COURSE")).thenReturn(List.of(def));
        when(globalParameterRepository.findByParamKeyIn(List.of(KEY))).thenReturn(List.of(global));
        when(parameterMapper.toDto(global)).thenReturn(ParameterResponseDto.builder().key(KEY).version(4).build());

        // WHEN
        List<ParameterResponseDto> result = service.getCourseDefaults();

        // THEN
        assertEquals(1, result.size());
        assertEquals("COURSE", result.get(0).getParameterType());
        assertEquals(Map.of("min", 1, "max", 10), result.get(0).getConstraints());
        verify(parameterDefinitionRepository).findByParameterType("COURSE");
    }

    @Test
    @DisplayName("getCourseDefaults skips definitions without a global value")
    void getCourseDefaults_definitionWithoutGlobal_isSkipped() {
        // GIVEN
        when(parameterDefinitionRepository.findByParameterType("COURSE"))
                .thenReturn(List.of(definition(KEY, "COURSE")));
        when(globalParameterRepository.findByParamKeyIn(List.of(KEY))).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = service.getCourseDefaults();

        // THEN
        assertTrue(result.isEmpty());
        verifyNoInteractions(parameterMapper);
    }

    @Test
    @DisplayName("getCourseDefaults returns empty list when there are no COURSE definitions")
    void getCourseDefaults_noDefinitions_returnsEmpty() {
        // GIVEN
        when(parameterDefinitionRepository.findByParameterType("COURSE")).thenReturn(List.of());
        when(globalParameterRepository.findByParamKeyIn(List.of())).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = service.getCourseDefaults();

        // THEN
        assertTrue(result.isEmpty());
    }

    @Test
    @DisplayName("getCourseDefault returns the COURSE parameter with type and constraints")
    void getCourseDefault_courseKey_returnsMapped() {
        // GIVEN
        GlobalParameter global = global(KEY, 4);
        when(parameterDefinitionRepository.findById(KEY)).thenReturn(Optional.of(definition(KEY, "COURSE")));
        when(globalParameterRepository.findByParamKey(KEY)).thenReturn(Optional.of(global));
        when(parameterMapper.toDto(global)).thenReturn(ParameterResponseDto.builder().key(KEY).version(4).build());

        // WHEN
        ParameterResponseDto result = service.getCourseDefault(KEY);

        // THEN
        assertEquals(KEY, result.getKey());
        assertEquals("COURSE", result.getParameterType());
        assertEquals(Map.of("min", 1, "max", 10), result.getConstraints());
    }

    @Test
    @DisplayName("getCourseDefault throws not found for a SYSTEM parameter")
    void getCourseDefault_systemKey_throwsNotFound() {
        // GIVEN
        when(parameterDefinitionRepository.findById(SYSTEM_KEY))
                .thenReturn(Optional.of(definition(SYSTEM_KEY, "SYSTEM")));

        // WHEN / THEN
        assertThrows(ParameterNotFoundException.class, () -> service.getCourseDefault(SYSTEM_KEY));
        verifyNoInteractions(globalParameterRepository);
    }

    @Test
    @DisplayName("getCourseDefault throws not found for an unknown key")
    void getCourseDefault_unknownKey_throwsNotFound() {
        // GIVEN
        when(parameterDefinitionRepository.findById("NOPE")).thenReturn(Optional.empty());

        // WHEN / THEN
        assertThrows(ParameterNotFoundException.class, () -> service.getCourseDefault("NOPE"));
    }

    @Test
    @DisplayName("getCourseDefault throws not found when the global value is missing")
    void getCourseDefault_missingGlobal_throwsNotFound() {
        // GIVEN
        when(parameterDefinitionRepository.findById(KEY)).thenReturn(Optional.of(definition(KEY, "COURSE")));
        when(globalParameterRepository.findByParamKey(KEY)).thenReturn(Optional.empty());

        // WHEN / THEN
        assertThrows(ParameterNotFoundException.class, () -> service.getCourseDefault(KEY));
    }

    @Test
    @DisplayName("validateCourseOverride returns valid result with the global version")
    void validateCourseOverride_validValue_returnsValidWithVersion() {
        // GIVEN
        ParameterDefinition def = definition(KEY, "COURSE");
        when(parameterDefinitionRepository.findById(KEY)).thenReturn(Optional.of(def));
        when(parameterValidationService.validate(def, 5)).thenReturn(ValidationResult.valid());
        when(globalParameterRepository.findByParamKey(KEY)).thenReturn(Optional.of(global(KEY, 4)));

        // WHEN
        ValidationResult result = service.validateCourseOverride(KEY, 5);

        // THEN
        assertTrue(result.isValid());
        assertTrue(result.getErrors().isEmpty());
        assertEquals(4, result.getGlobalVersion());
    }

    @Test
    @DisplayName("validateCourseOverride returns the errors and the version for an invalid value")
    void validateCourseOverride_invalidValue_returnsErrorsWithVersion() {
        // GIVEN
        ParameterDefinition def = definition(KEY, "COURSE");
        ValidationError error = ValidationError.builder()
                .field("value").code("OUT_OF_RANGE").message("must be between 1 and 10").build();
        when(parameterDefinitionRepository.findById(KEY)).thenReturn(Optional.of(def));
        when(parameterValidationService.validate(def, -5)).thenReturn(ValidationResult.invalid(error));
        when(globalParameterRepository.findByParamKey(KEY)).thenReturn(Optional.of(global(KEY, 4)));

        // WHEN
        ValidationResult result = service.validateCourseOverride(KEY, -5);

        // THEN
        assertFalse(result.isValid());
        assertEquals(List.of(error), result.getErrors());
        assertEquals(4, result.getGlobalVersion());
    }

    @Test
    @DisplayName("validateCourseOverride leaves the version null when the global value is missing")
    void validateCourseOverride_missingGlobal_versionIsNull() {
        // GIVEN
        ParameterDefinition def = definition(KEY, "COURSE");
        when(parameterDefinitionRepository.findById(KEY)).thenReturn(Optional.of(def));
        when(parameterValidationService.validate(def, 5)).thenReturn(ValidationResult.valid());
        when(globalParameterRepository.findByParamKey(KEY)).thenReturn(Optional.empty());

        // WHEN
        ValidationResult result = service.validateCourseOverride(KEY, 5);

        // THEN
        assertNull(result.getGlobalVersion());
    }

    @Test
    @DisplayName("validateCourseOverride throws not found for a SYSTEM parameter without validating")
    void validateCourseOverride_systemKey_throwsNotFound() {
        // GIVEN
        when(parameterDefinitionRepository.findById(SYSTEM_KEY))
                .thenReturn(Optional.of(definition(SYSTEM_KEY, "SYSTEM")));

        // WHEN / THEN
        assertThrows(ParameterNotFoundException.class, () -> service.validateCourseOverride(SYSTEM_KEY, 5));
        verify(parameterValidationService, never()).validate(any(ParameterDefinition.class), any());
    }

    @Test
    @DisplayName("validateCourseOverride throws not found for an unknown key")
    void validateCourseOverride_unknownKey_throwsNotFound() {
        // GIVEN
        when(parameterDefinitionRepository.findById("NOPE")).thenReturn(Optional.empty());

        // WHEN / THEN
        assertThrows(ParameterNotFoundException.class, () -> service.validateCourseOverride("NOPE", 5));
    }
}
