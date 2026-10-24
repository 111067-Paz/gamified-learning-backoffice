# SKILL — Migración Flyway

> Convención del repo: migraciones **aditivas**, numeradas y aplicadas una sola vez.

## 1. Numeración y nombre

- Formato: `V<n>__descripcion_en_snake_case.sql` en `src/main/resources/db/migration/`.
- `n` = **máximo actual + 1**. El repo ya tiene huecos (`V9..V13` no existen): **no los rellenes**.
- Un archivo por cambio lógico. Si el cambio es grande, dividilo por tabla/propósito, no por línea.
- Nunca renombres ni edites una migración ya aplicada en `develop`: creá una nueva.
- El comentario de cabecera dice **qué**, **quién** y **qué historia/tarea** lo pide.

## 2. Esquema explícito

- Calificá siempre el esquema: `administration.*` o `reporting.*`.
- No uses `SET search_path` en la migración.
- `ddl-auto=validate`: si la entidad y la tabla no coinciden, la app **no arranca**.

## 3. Estilo seguro

- `CREATE TABLE IF NOT EXISTS`, `ADD COLUMN IF NOT EXISTS` cuando la migración pueda reejecutarse
  en un entorno de prueba.
- Nombres explícitos para constraints: `pk_`, `fk_`, `uk_`, `ck_`, `idx_`.
- `COMMENT ON TABLE/COLUMN` para las tablas nuevas.
- Índices para toda FK que se filtre o se use en un `JOIN` de reportes.
- Fechas `TIMESTAMPTZ`; montos `NUMERIC`; texto libre `TEXT` si puede crecer.
- `CHECK` para enums y rangos (`value_type IN (...)`, `version >= 1`, `duration_minutes % 15 = 0`).

## 4. Seeds de parámetros

Si sembrás un `PAR-*`:

1. Insertá en `administration.global_parameter`.
2. Insertá **en la misma migración** la fila correspondiente en
   `administration.global_parameter_history`.
3. Usá `ON CONFLICT ... DO NOTHING` para no pisar un valor que un ADMIN ya cambió.
4. Verificá que las claves del JSON respeten el contrato (PAR-12 en `snake_case` desde V31;
   PAR-14 con `average`, no `promedio`).
5. Si el parámetro es dinámico, agregá también su `parameter_definition` y su capability.

## 5. RLS (solo `reporting`)

Para una tabla nueva que se lea por curso:

```sql
ALTER TABLE reporting.mi_tabla ENABLE ROW LEVEL SECURITY;
ALTER TABLE reporting.mi_tabla FORCE ROW LEVEL SECURITY;

CREATE POLICY mi_tabla_course_scope ON reporting.mi_tabla
    USING (course_id = current_setting('app.current_course', true)
           OR current_setting('app.current_course', true) = 'ALL');
```

- `ENABLE` + `FORCE`; el dueño de la tabla también queda sujeto.
- La app debe conectarse con un rol **sin** `SUPERUSER` ni `BYPASSRLS`.
- Si la tabla tiene datos existentes, revisá que la política no los oculte.

## 6. Tipos y datos existentes

- Al agregar una columna `NOT NULL`, primero agregala nullable, backfilleá y después poné el
  `NOT NULL` (o usá un `DEFAULT`).
- Al cambiar un tipo, verificá que Hibernate valide el nuevo tipo.
- Si la migración normaliza datos (por ejemplo V30 con las tasas por desafío), documentá el
  reproceso en el comentario de cabecera.

## 7. Tests

- Test de integración con Testcontainers que levante Flyway desde cero:
  `src/test/java/ar/edu/utn/frc/tup/p4/migrations/`.
- Para un cambio de datos, un test que inserte una fila en el formato viejo y verifique la
  migración.
- Para RLS, un test con un rol sin privilegios que compruebe que ve solo su curso.
- `FlywayMigrationsIntegrationTest` es la referencia: si agregás una migración y este test no
  corre, el esquema no está validado.

## 8. Checklist

- [ ] Número siguiente, sin reutilizar huecos.
- [ ] Esquema calificado.
- [ ] Constraints e índices con nombre.
- [ ] Comentarios de tabla/columna en tablas nuevas.
- [ ] Seed + historial en la misma migración.
- [ ] RLS si la tabla se lee por curso.
- [ ] Entidad JPA alineada (`ddl-auto=validate`).
- [ ] Test de migración en verde.
- [ ] `docs/backend/docs/04-modelo-datos.md` actualizado.
