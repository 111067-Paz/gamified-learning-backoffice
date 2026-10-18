package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.entities.ParameterDefinition;
import ar.edu.utn.frc.tup.p4.administration.exceptions.InvalidParameterValueException;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;
import ar.edu.utn.frc.tup.p4.administration.mappers.GlobalParameterMapper;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterHistoryRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.repositories.ParameterDefinitionRepository;
import ar.edu.utn.frc.tup.p4.administration.services.AdministrativeAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterChangeRecorder;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.ParameterValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.impl.ArrayValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.impl.BooleanValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.impl.DecimalValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.impl.IntegerValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.impl.JsonStructureValidationStrategy;
import ar.edu.utn.frc.tup.p4.administration.services.strategies.impl.StringValidationStrategy;
import ar.edu.utn.frc.tup.p4.common.exceptions.BusinessRuleViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The PUT of a global parameter with the real validation service and the real
 * strategies: a rejected value answers 400 or 422 and nothing is written. The
 * messages are tested in each strategy.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
@DisplayName("GlobalParameterServiceImpl.update with the real validation")
class GlobalParameterUpdateValidationTest {

    /** Definitions as V35 seeds them, for the keys of these scenarios. */
    private static final Map<String, ParameterDefinition> DEFINITIONS = seededDefinitions();

    @Mock
    private GlobalParameterRepository globalParameterRepository;

    @Mock
    private GlobalParameterHistoryRepository globalParameterHistoryRepository;

    @Mock
    private IdempotencyKeyGuard idempotencyKeyGuard;

    @Mock
    private ParameterChangeRecorder parameterChangeRecorder;

    @Mock
    private AdministrativeAuditPublisher administrativeAuditPublisher;

    @Mock
    private ParameterDefinitionRepository parameterDefinitionRepository;

    private GlobalParameterServiceImpl service;

    @BeforeEach
    void setUp() {
        List<ParameterValidationStrategy> strategies = List.of(
                new IntegerValidationStrategy(),
                new DecimalValidationStrategy(),
                new BooleanValidationStrategy(),
                new StringValidationStrategy(),
                new ArrayValidationStrategy(),
                new JsonStructureValidationStrategy());
        ParameterValidationServiceImpl validation =
                new ParameterValidationServiceImpl(strategies, parameterDefinitionRepository);
        service = new GlobalParameterServiceImpl(globalParameterRepository, globalParameterHistoryRepository,
                new GlobalParameterMapper(), idempotencyKeyGuard, parameterChangeRecorder,
                administrativeAuditPublisher, validation);
    }

    @ParameterizedTest(name = "{0}: {3}")
    @MethodSource("rejectedValues")
    @DisplayName("update should reject the value with the status of its rule and write nothing")
    void update_invalidValue_isRejectedAndNothingIsWritten(String key, Object value,
                                                           Class<? extends RuntimeException> expected,
                                                           String scenario) {
        // GIVEN
        givenStoredParameter(key);
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder().value(value).reason("Cambio").build();

        // WHEN
        RuntimeException thrown = assertThrows(RuntimeException.class,
                () -> service.update(key, request, "k", "admin"));

        // THEN
        assertEquals(expected, thrown.getClass(), scenario);
        verifyNothingWasWritten();
    }

    @Test
    @DisplayName("update should accept a valid value and write it")
    void update_validValue_isAcceptedAndWritten() {
        // GIVEN
        String key = "PAR-13";
        givenStoredParameter(key);
        when(globalParameterRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder().value(5).reason("Cambio").build();

        // WHEN
        ParameterResponseDto response = service.update(key, request, "k", "admin");

        // THEN
        assertEquals(5, response.getValue());
        verify(globalParameterRepository).saveAndFlush(any());
    }

    @Test
    @DisplayName("update should answer not found when the key has no definition and write nothing")
    void update_keyWithoutDefinition_isNotFoundAndNothingIsWritten() {
        // GIVEN: the global parameter exists but no definition describes it
        String key = "PAR-13";
        when(idempotencyKeyGuard.findCached("k")).thenReturn(Optional.empty());
        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(storedParameter(key)));
        when(parameterDefinitionRepository.findById(key)).thenReturn(Optional.empty());
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder().value(5).reason("Cambio").build();

        // WHEN
        ParameterNotFoundException thrown = assertThrows(ParameterNotFoundException.class,
                () -> service.update(key, request, "k", "admin"));

        // THEN
        assertEquals("Parameter not found with key: " + key, thrown.getMessage());
        verifyNothingWasWritten();
    }

    private static Stream<Arguments> rejectedValues() {
        Class<InvalidParameterValueException> badRequest = InvalidParameterValueException.class;
        Class<BusinessRuleViolationException> unprocessable = BusinessRuleViolationException.class;
        return Stream.of(
                Arguments.of("PAR-13", null, badRequest, "null value"),
                Arguments.of("PAR-13", 2.5, badRequest, "decimal where a whole number is needed"),
                Arguments.of("PAR-13", 0, badRequest, "zero below the minimum"),
                Arguments.of("PAR-04", -0.01, badRequest, "negative percentage"),
                Arguments.of("PAR-04", 100.01, badRequest, "percentage above 100"),
                Arguments.of("PAR-04", 15.5, badRequest, "decimal percentage"),
                Arguments.of("PAR-10", "25", badRequest, "text for a numeric parameter"),
                Arguments.of("PAR-15", "   ", badRequest, "blank text"),
                Arguments.of("PAR-15", 123, badRequest, "number for a text parameter"),
                Arguments.of("PAR-19", -0.1, badRequest, "negative decimal percentage"),
                Arguments.of("PAR-19", 100.1, badRequest, "decimal percentage above 100"),
                Arguments.of("PAR-20", 0, badRequest, "below 1 hour"),
                Arguments.of("PAR-20", 169, badRequest, "above 168 hours"),
                Arguments.of("PAR-20", 12.5, badRequest, "decimal hours"),
                Arguments.of("PAR-22", 0, badRequest, "below 1 challenge"),
                Arguments.of("PAR-22", 21, badRequest, "above 20 challenges"),
                Arguments.of("PAR-23", 0, badRequest, "below 1 minute"),
                Arguments.of("PAR-23", 121, badRequest, "above 120 minutes"),
                Arguments.of("PAR-01", Map.of(), badRequest, "empty map"),
                Arguments.of("PAR-01", difficulties(1000, 250, 500), unprocessable, "easy above medium and hard"));
    }

    private static Map<String, Object> difficulties(int easy, int medium, int hard) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("easy", easy);
        value.put("medium", medium);
        value.put("hard", hard);
        return value;
    }

    private static Map<String, ParameterDefinition> seededDefinitions() {
        Map<String, ParameterDefinition> definitions = new LinkedHashMap<>();
        definitions.put("PAR-04", integerDefinition("PAR-04", 0, 100));
        definitions.put("PAR-10", integerDefinition("PAR-10", 0, 100));
        definitions.put("PAR-19", integerDefinition("PAR-19", 0, 100));
        definitions.put("PAR-13", integerDefinition("PAR-13", 1, Integer.MAX_VALUE));
        definitions.put("PAR-20", integerDefinition("PAR-20", 1, 168));
        definitions.put("PAR-22", integerDefinition("PAR-22", 1, 20));
        definitions.put("PAR-23", integerDefinition("PAR-23", 1, 120));
        definitions.put("PAR-15", definition("PAR-15", "STRING", mapOf("type", "string", "min_length", 1)));
        definitions.put("PAR-01", definition("PAR-01", "OBJECT", mapOf("type", "object", "rule", "difficulty_xp")));
        return definitions;
    }

    private static ParameterDefinition integerDefinition(String key, int min, int max) {
        return definition(key, "INTEGER", mapOf("min", min, "max", max));
    }

    private static ParameterDefinition definition(String key, String valueType, Map<String, Object> rules) {
        return ParameterDefinition.builder()
                .paramKey(key)
                .valueType(valueType)
                .validationRules(rules)
                .build();
    }

    private static Map<String, Object> mapOf(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static GlobalParameter storedParameter(String key) {
        return GlobalParameter.builder().paramKey(key).value(1).version(1).build();
    }

    private void givenStoredParameter(String key) {
        when(idempotencyKeyGuard.findCached("k")).thenReturn(Optional.empty());
        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(storedParameter(key)));
        when(parameterDefinitionRepository.findById(key)).thenReturn(Optional.of(DEFINITIONS.get(key)));
    }

    private void verifyNothingWasWritten() {
        verify(globalParameterRepository, never()).saveAndFlush(any());
        verify(globalParameterHistoryRepository, never()).save(any());
        verifyNoInteractions(parameterChangeRecorder, administrativeAuditPublisher);
    }
}
