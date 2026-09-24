package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterAuditPublisher;
import ar.edu.utn.frc.tup.p4.administration.services.ParameterChangeRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Unit tests for GlobalParameterServiceImpl (US-01 T7 / T12)")
class GlobalParameterServiceImplTest {

    @Mock
    private GlobalParameterRepository globalParameterRepository;

    @Mock
    private IdempotencyKeyGuard idempotencyKeyGuard;

    @Mock
    private ParameterChangeRecorder parameterChangeRecorder;

    @Mock
    private ParameterAuditPublisher parameterAuditPublisher;

    @Spy
    private ModelMapper modelMapper = new ModelMapper();

    @InjectMocks
    private GlobalParameterServiceImpl globalParameterService;

    private GlobalParameter sampleParameter;

    @BeforeEach
    void setUp() {
        sampleParameter = GlobalParameter.builder()
                .id(UUID.randomUUID())
                .paramKey("PAR-13")
                .name("Máximo de reintentos")
                .description("Límite de reintentos por desafío")
                .value(3)
                .version(1)
                .updatedBy("SYSTEM_SEED")
                .updatedAt(LocalDateTime.now().minusDays(1))
                .build();
    }

    @Test
    @DisplayName("findAll should return the mapped list of existing parameters")
    void findAll_conRegistros_retornaListaMapeada() {
        // GIVEN
        when(globalParameterRepository.findAll()).thenReturn(List.of(sampleParameter));

        // WHEN
        List<ParameterResponseDto> result = globalParameterService.findAll();

        // THEN
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("PAR-13", result.getFirst().getKey());
        assertEquals(3, result.getFirst().getValue());
        assertEquals(1, result.getFirst().getVersion());
        verify(globalParameterRepository).findAll();
    }

    @Test
    @DisplayName("findAll should return an empty list when there are no parameters")
    void findAll_sinRegistros_retornaListaVacia() {
        // GIVEN
        when(globalParameterRepository.findAll()).thenReturn(List.of());

        // WHEN
        List<ParameterResponseDto> result = globalParameterService.findAll();

        // THEN
        assertNotNull(result);
        assertTrue(result.isEmpty());
        verify(globalParameterRepository).findAll();
    }

    @Test
    @DisplayName("findByKey should return the matching DTO when the parameter exists")
    void findByKey_claveExistente_retornaDto() {
        // GIVEN
        when(globalParameterRepository.findByParamKey("PAR-13")).thenReturn(Optional.of(sampleParameter));

        // WHEN
        ParameterResponseDto result = globalParameterService.findByKey("PAR-13");

        // THEN
        assertNotNull(result);
        assertEquals("PAR-13", result.getKey());
        assertEquals(3, result.getValue());
        assertEquals(1, result.getVersion());
        verify(globalParameterRepository).findByParamKey("PAR-13");
    }

    @Test
    @DisplayName("findByKey should throw NoSuchElementException when the parameter does not exist")
    void findByKey_claveInexistente_lanzaNoSuchElementException() {
        // GIVEN
        when(globalParameterRepository.findByParamKey("PAR-99")).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(NoSuchElementException.class, () -> globalParameterService.findByKey("PAR-99"));
        verify(globalParameterRepository).findByParamKey("PAR-99");
    }

    @Test
    @DisplayName("update should bump the version, update fields and return the DTO with the new version")
    void update_valorValido_incrementaVersionYRetornaDto() {
        // GIVEN
        String key = "PAR-13";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(5)
                .reason("Ajuste acordado en reunión pedagógica")
                .build();
        String actorId = "USR-ADMIN-10";
        String idempotencyKey = "uuid-idem-001";

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ParameterResponseDto result = globalParameterService.update(key, request, idempotencyKey, actorId);

        // THEN
        assertNotNull(result);
        assertEquals("PAR-13", result.getKey());
        assertEquals(5, result.getValue());
        assertEquals(2, result.getVersion());
        assertEquals(actorId, sampleParameter.getUpdatedBy());
        verify(globalParameterRepository).findByParamKey(key);
        verify(globalParameterRepository).save(sampleParameter);
        verify(parameterAuditPublisher).publishParameterChangedAudit(any(), any(), any());
    }

    @Test
    @DisplayName("update should initialize the version at 1 when the previous version was null")
    void update_versionPreviaNula_inicializaVersionEnUno() {
        // GIVEN
        String key = "PAR-13";
        sampleParameter.setVersion(null);
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(4)
                .reason("Ajuste de versión inicial")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        ParameterResponseDto result = globalParameterService.update(key, request, "idem-key", "admin");

        // THEN
        assertNotNull(result);
        assertEquals(1, result.getVersion());
    }

    @Test
    @DisplayName("update should allow percentages at the valid boundaries 0 and 100")
    void update_porcentajeLimitesValidos_actualizaCorrectamente() {
        // GIVEN
        String key = "PAR-04";
        GlobalParameter param04 = GlobalParameter.builder()
                .paramKey(key)
                .value(15)
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param04));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN: lower bound 0%
        UpdateParameterRequestDto requestMin = UpdateParameterRequestDto.builder().value(0).reason("Sin variacion").build();
        ParameterResponseDto resultMin = globalParameterService.update(key, requestMin, "k1", "admin");

        // THEN
        assertEquals(0, resultMin.getValue());
        assertEquals(2, resultMin.getVersion());

        // WHEN: upper bound 100%
        UpdateParameterRequestDto requestMax = UpdateParameterRequestDto.builder().value(100.0).reason("Maxima variacion").build();
        ParameterResponseDto resultMax = globalParameterService.update(key, requestMax, "k2", "admin");

        // THEN
        assertEquals(100.0, resultMax.getValue());
        assertEquals(3, resultMax.getVersion());
    }

    @Test
    @DisplayName("update should throw IllegalArgumentException when the percentage is below 0 or above 100")
    void update_porcentajeFueraDeRango_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-05";
        GlobalParameter param05 = GlobalParameter.builder()
                .paramKey(key)
                .value(20)
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param05));

        // WHEN & THEN: below 0
        UpdateParameterRequestDto reqNegativo = UpdateParameterRequestDto.builder().value(-0.01).reason("Negativo").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, reqNegativo, "k", "admin"));

        // WHEN & THEN: above 100
        UpdateParameterRequestDto reqExceso = UpdateParameterRequestDto.builder().value(100.01).reason("Exceso").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, reqExceso, "k", "admin"));
    }

    @Test
    @DisplayName("update should validate positive integers (PAR-08, PAR-16, PAR-17, PAR-18)")
    void update_enterosPositivos_validaLimites() {
        // GIVEN
        String key = "PAR-18";
        GlobalParameter param18 = GlobalParameter.builder()
                .paramKey(key)
                .value(5)
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param18));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN & THEN: zero or negative value is invalid
        UpdateParameterRequestDto reqCero = UpdateParameterRequestDto.builder().value(0).reason("Cero respuestas").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, reqCero, "k", "admin"));

        UpdateParameterRequestDto reqNeg = UpdateParameterRequestDto.builder().value(-5).reason("Negativo").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, reqNeg, "k", "admin"));

        // WHEN: valid positive value (1)
        UpdateParameterRequestDto reqValido = UpdateParameterRequestDto.builder().value(1).reason("Minimo valido").build();
        ParameterResponseDto result = globalParameterService.update(key, reqValido, "k", "admin");

        // THEN
        assertEquals(1, result.getValue());
    }

    @Test
    @DisplayName("update should support valid numeric strings for percentage or integer parameters")
    void update_stringNumericoValido_parseaYActualiza() {
        // GIVEN
        String key = "PAR-10";
        GlobalParameter param10 = GlobalParameter.builder()
                .paramKey(key)
                .value(10)
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param10));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder().value("25.5").reason("String valido").build();
        ParameterResponseDto result = globalParameterService.update(key, request, "k", "admin");

        // THEN
        assertEquals("25.5", result.getValue());
        assertEquals(2, result.getVersion());
    }

    @Test
    @DisplayName("update should throw IllegalArgumentException for a non-numeric string on a numeric parameter")
    void update_stringNoNumerico_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-10";
        GlobalParameter param10 = GlobalParameter.builder()
                .paramKey(key)
                .value(10)
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param10));

        // WHEN & THEN
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder().value("abc").reason("String invalido").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "k", "admin"));
    }

    @Test
    @DisplayName("update should validate the map structure for composite parameters (PAR-01, PAR-02, PAR-09, PAR-14)")
    void update_mapaEstructura_validaCorrectamente() {
        // GIVEN
        String key = "PAR-01";
        GlobalParameter param01 = GlobalParameter.builder()
                .paramKey(key)
                .value(Map.of("easy", 100, "medium", 250, "hard", 500))
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param01));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN: valid map value
        Map<String, Integer> nuevoMapa = Map.of("easy", 150, "medium", 300, "hard", 600);
        UpdateParameterRequestDto reqValido = UpdateParameterRequestDto.builder().value(nuevoMapa).reason("Aumento de XP").build();
        ParameterResponseDto result = globalParameterService.update(key, reqValido, "k", "admin");

        // THEN
        assertEquals(nuevoMapa, result.getValue());

        // WHEN & THEN: empty map is invalid
        UpdateParameterRequestDto reqVacio = UpdateParameterRequestDto.builder().value(Map.of()).reason("Vacio").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, reqVacio, "k", "admin"));

        // WHEN & THEN: unsupported type (e.g. a number instead of a map or JSON string)
        UpdateParameterRequestDto reqTipoInvalido = UpdateParameterRequestDto.builder().value(12345).reason("Invalido").build();
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, reqTipoInvalido, "k", "admin"));
    }

    @Test
    @DisplayName("update should allow changes to parameters with no specific rule (PAR-15)")
    void update_parametroSinReglaEspecifica_actualizaCorrectamente() {
        // GIVEN
        String key = "PAR-15";
        GlobalParameter param15 = GlobalParameter.builder()
                .paramKey(key)
                .value("mensual")
                .version(1)
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param15));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder().value("trimestral").reason("Ajuste periodo").build();
        ParameterResponseDto result = globalParameterService.update(key, request, "k", "admin");

        // THEN
        assertEquals("trimestral", result.getValue());
        assertEquals(2, result.getVersion());
    }

    @Test
    @DisplayName("update should throw NoSuchElementException when the parameter does not exist")
    void update_claveInexistente_lanzaNoSuchElementException() {
        // GIVEN
        String key = "PAR-99";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(10)
                .reason("Inexistente")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(NoSuchElementException.class, () -> globalParameterService.update(key, request, "k", "admin"));
    }

    @Test
    @DisplayName("update should throw IllegalArgumentException when the value is null")
    void update_valorNulo_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-13";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(null)
                .reason("Nulo")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "k", "admin"));
    }

    @Test
    @DisplayName("update should return the guard's cached response without touching the registry (US-01 T12)")
    void update_idempotencyKeyConRespuestaCacheada_retornaEsaRespuestaSinModificarNada() {
        // GIVEN: the guard already has a cached response for this key
        String idempotencyKey = "uuid-idem-existente";
        ParameterResponseDto respuestaOriginal = ParameterResponseDto.builder()
                .key("PAR-13").value(99).version(7).build();
        when(idempotencyKeyGuard.findCached(idempotencyKey)).thenReturn(Optional.of(respuestaOriginal));

        // WHEN: the same key is replayed with a different body (value 999 instead of 99)
        UpdateParameterRequestDto reintento = UpdateParameterRequestDto.builder()
                .value(999).reason("Reintento con body distinto").build();
        ParameterResponseDto result = globalParameterService.update("PAR-13", reintento, idempotencyKey, "admin");

        // THEN: the cached result is returned, without touching the parameter registry or the guard
        assertEquals(99, result.getValue());
        assertEquals(7, result.getVersion());
        verify(globalParameterRepository, never()).findByParamKey(any());
        verify(globalParameterRepository, never()).save(any());
        verify(idempotencyKeyGuard, never()).remember(any(), any(), any());
    }

    @Test
    @DisplayName("a successful update should register the response with the Idempotency-Key guard (US-01 T12)")
    void update_exitoso_registraLaRespuestaEnElGuard() {
        // GIVEN: the guard has no previous response for this key
        String idempotencyKey = "uuid-idem-nueva";
        String key = "PAR-13";
        when(idempotencyKeyGuard.findCached(idempotencyKey)).thenReturn(Optional.empty());
        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));
        when(globalParameterRepository.save(any(GlobalParameter.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // WHEN
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(8).reason("Primer pedido con esta clave").build();
        ParameterResponseDto result = globalParameterService.update(key, request, idempotencyKey, "admin");

        // THEN: the change is applied and the guard is asked to remember the key with the resulting response
        assertEquals(8, result.getValue());
        verify(idempotencyKeyGuard).remember(idempotencyKey, key, result);
    }
}
