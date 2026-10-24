# SKILL — Estructurar un caso de uso

> En este repo **no hay Command/Handler ni bus de comandos**. Un caso de uso es un método de la
> interfaz de servicio (`<contexto>/services/XxxService`) implementado en
> `<contexto>/services/impl/XxxServiceImpl`.

## Pasos

1. **Nombrá el caso de uso por su verbo de negocio:** `updateGlobalParameter`, `createExportJob`,
   `recomputeRisk`. No lo nombres por la tabla ni por el endpoint.
2. **Definí la interfaz** en `services/`. El controller depende de la interfaz, nunca de la
   implementación.
3. **Implementá en `services/impl/`** con inyección por constructor
   (`@RequiredArgsConstructor`, `private final`).
4. **Separás tres cosas:**
   - **Validación de forma:** Jakarta Validation en el DTO del controller.
   - **Regla de negocio:** en el servicio o en una clase de reglas/estrategia pura.
   - **Persistencia y efectos:** repositorio + outbox, dentro de la transacción.
5. **Transacción:**
   - Lectura: `@Transactional(readOnly = true)`.
   - Escritura: `@Transactional`.
   - Evento: `DomainEventOutbox.append(...)` con `Propagation.MANDATORY` (ver `SKILL-evento.md`).
6. **Auditoría:** si es una operación administrativa sensible, publicá el evento de auditoría con
   `AdministrativeAuditPublisher.publish(...)` dentro de la misma transacción. No escribas la
   auditoría desde el controller.
7. **Errores:** excepciones de `common/exceptions` con un `BackofficeErrorCode`
   (ver `rules/RULES-errores.md`).
8. **Tests:** unitario de la regla (Mockito) + integración si toca DB, Kafka o seguridad.

## Patrones que realmente se usan

| Patrón | Dónde | Para qué |
|---|---|---|
| **Strategy** | `ParameterValidationService` + `*ValidationStrategy` | Validar el valor de un parámetro según su tipo, sin `switch` por clave |
| **Transactional Outbox** | `DomainEventOutbox` + `outbox_message` | Evento y cambio en la misma transacción |
| **Registry / catálogo** | `parameter_definition`, `parameter_capability` | Metadatos que gobiernan validación y drift |
| **Projection** | `ReadModelProjector` + `projection_checkpoint` | Pasar de eventos crudos a read model por lotes |
| **Resolver de alcance** | `ReportScopeResolver` + RLS | Aplicar `app.current_course` en cada lectura de reportes |
| **Facade / cliente** | `T07LlmAdminClient`, `T02MembershipClient` | Encapsular otro micro, timeouts, reintentos y token de servicio |
| **Specification** | Filtros de auditoría (`AuditHistorySpecifications`) | Combinar filtros sin `if` anidados |

**No** se usan: Command bus, Mediator, Repository genérico, MapStruct, DTOs de dominio expuestos.

## Esqueleto

```java
public interface ExportService {
    ExportJobResponseDto create(String requesterId, ExportRequestDto request);
}

@Service
@RequiredArgsConstructor
public class ExportServiceImpl implements ExportService {

    private final ExportJobRepository repository;
    private final ReportScopeResolver scopeResolver;
    private final ExportJobMapper mapper;

    @Override
    @Transactional
    public ExportJobResponseDto create(String requesterId, ExportRequestDto request) {
        ReportScope scope = scopeResolver.resolve(request.getCourseId());
        ExportJob job = new ExportJob();
        // ... completar el job con el scope resuelto y persistirlo ...
        job = repository.save(job);
        // El worker asíncrono publica EXPORT_READY cuando termina.
        return mapper.toResponse(job);
    }
}
```

## Anti-patrones

- Reglas de negocio en el controller.
- Entidades JPA como request/response.
- `new ModelMapper()` dentro de un servicio.
- Llamar a la base de otro micro o leer sus tablas.
- Publicar a Kafka fuera del outbox.
- Implementar dominios de otros equipos (usuarios, cursos, desafíos, economía).
- `switch` por clave de parámetro: usá la estrategia registrada en la definición.

> Ver `docs/backend/docs/06-patrones.md` para el mapa completo.
