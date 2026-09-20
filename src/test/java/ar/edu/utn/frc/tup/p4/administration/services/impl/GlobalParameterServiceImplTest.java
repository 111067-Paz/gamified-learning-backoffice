package ar.edu.utn.frc.tup.p4.administration.services.impl;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.UpdateParameterRequestDto;
import ar.edu.utn.frc.tup.p4.administration.entities.GlobalParameter;
import ar.edu.utn.frc.tup.p4.administration.repositories.GlobalParameterRepository;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Tests unitarios para GlobalParameterServiceImpl")
class GlobalParameterServiceImplTest {

    @Mock
    private GlobalParameterRepository globalParameterRepository;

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
                .updatedAt(LocalDateTime.now())
                .build();
    }

    @Test
    @DisplayName("findAll debe retornar la lista mapeada de parámetros existentes")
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
    @DisplayName("findAll debe retornar una lista vacía si no hay parámetros")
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
    @DisplayName("findByKey debe retornar el DTO correspondiente si el parámetro existe")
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
    @DisplayName("findByKey debe lanzar NoSuchElementException si el parámetro no existe")
    void findByKey_claveInexistente_lanzaNoSuchElementException() {
        // GIVEN
        when(globalParameterRepository.findByParamKey("PAR-99")).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(NoSuchElementException.class, () -> globalParameterService.findByKey("PAR-99"));
        verify(globalParameterRepository).findByParamKey("PAR-99");
    }

    @Test
    @DisplayName("update debe incrementar la versión, actualizar campos y retornar el DTO con nueva versión")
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
        assertEquals(2, result.getVersion()); // Versión incrementada de 1 a 2
        assertEquals(actorId, sampleParameter.getUpdatedBy());
        verify(globalParameterRepository).findByParamKey(key);
        verify(globalParameterRepository).save(sampleParameter);
    }

    @Test
    @DisplayName("update debe lanzar NoSuchElementException si la clave no existe")
    void update_claveInexistente_lanzaNoSuchElementException() {
        // GIVEN
        String key = "PAR-99";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(10)
                .reason("Ajuste inexistente")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.empty());

        // WHEN & THEN
        assertThrows(NoSuchElementException.class, () -> globalParameterService.update(key, request, "idem-1", "admin"));
    }

    @Test
    @DisplayName("update debe lanzar IllegalArgumentException si el valor es nulo")
    void update_valorNulo_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-13";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(null)
                .reason("Intento de valor nulo")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "idem-1", "admin"));
    }

    @Test
    @DisplayName("update debe lanzar IllegalArgumentException si el porcentaje es menor a 0 o mayor a 100")
    void update_porcentajeInvalido_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-04";
        GlobalParameter param04 = GlobalParameter.builder()
                .paramKey(key)
                .value(15)
                .version(1)
                .build();
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(150) // Porcentaje inválido (> 100)
                .reason("Ajuste fuera de rango")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param04));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "idem-1", "admin"));
    }

    @Test
    @DisplayName("update debe lanzar IllegalArgumentException si reintentos es menor o igual a 0")
    void update_reintentosNegativos_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-13";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(0) // Inválido (debe ser > 0)
                .reason("Reintentos cero")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "idem-1", "admin"));
    }

    @Test
    @DisplayName("update debe lanzar IllegalArgumentException si estructura de mapa está vacía")
    void update_mapaVacio_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-01";
        GlobalParameter param01 = GlobalParameter.builder()
                .paramKey(key)
                .value(Map.of("easy", 100))
                .version(1)
                .build();
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(Map.of()) // Mapa vacío
                .reason("Mapa sin entradas")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(param01));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "idem-1", "admin"));
    }

    @Test
    @DisplayName("update debe lanzar IllegalArgumentException si se pasa un tipo no numérico a un parámetro numérico")
    void update_tipoNoNumerico_lanzaIllegalArgumentException() {
        // GIVEN
        String key = "PAR-13";
        UpdateParameterRequestDto request = UpdateParameterRequestDto.builder()
                .value(new Object())
                .reason("Objeto invalido")
                .build();

        when(globalParameterRepository.findByParamKey(key)).thenReturn(Optional.of(sampleParameter));

        // WHEN & THEN
        assertThrows(IllegalArgumentException.class, () -> globalParameterService.update(key, request, "idem-1", "admin"));
    }
}
