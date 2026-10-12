-- V33__integer_parameters_whole_numbers.sql
-- Los parametros enteros quedan guardados (y se sirven por el GET y por el evento) como enteros JSON.
-- Tarea: issue #172 (Accounting, Tema 08). Un valor como 3.0 o "3" lo rechazan los consumidores
-- (Accounting acepta solo Byte, Short, Integer o Long), asi que se reescribe como 3.
--
-- Alcanza PAR-12 (initial_lives, max_lives) y los escalares INTEGER que valida ScalarRules.
-- Solo toca una fila cuyo numero se escribe distinto (3.0 -> 3, "3" -> 3); si ya es entero no
-- hace nada, asi que correrla otra vez es inocua. Como en V31 y V32, deja una version nueva con
-- su fila de historial: los consumidores congelan la version, asi que el valor nuevo no puede
-- reutilizar el numero anterior.

-- Devuelve el entero de un numero sin parte decimal o de un texto numerico con ceros decimales;
-- cualquier otro valor (3.5, "abc", null, un numero demasiado grande) vuelve igual.
CREATE FUNCTION pg_temp.whole_int(v jsonb) RETURNS jsonb AS $$
    SELECT CASE
        WHEN jsonb_typeof(v) = 'number'
             AND abs((v #>> '{}')::numeric) < 9007199254740991
             AND (v #>> '{}')::numeric = trunc((v #>> '{}')::numeric)
            THEN to_jsonb(trunc((v #>> '{}')::numeric)::bigint)
        WHEN jsonb_typeof(v) = 'string'
             AND (v #>> '{}') ~ '^\s*-?[0-9]{1,15}(\.0+)?\s*$'
            THEN to_jsonb(trunc(btrim(v #>> '{}')::numeric)::bigint)
        ELSE v
    END
$$ LANGUAGE sql IMMUTABLE;

WITH normalized AS (
    UPDATE administration.global_parameter
    SET value = CASE param_key
                    WHEN 'PAR-12' THEN (value - 'initial_lives' - 'max_lives')
                        || jsonb_build_object('initial_lives', pg_temp.whole_int(value -> 'initial_lives'),
                                              'max_lives', pg_temp.whole_int(value -> 'max_lives'))
                    ELSE pg_temp.whole_int(value)
                END,
        version = version + 1,
        updated_by = 'SYSTEM_ALIGN',
        updated_at = CURRENT_TIMESTAMP
    WHERE (param_key = 'PAR-12'
           AND jsonb_typeof(value) = 'object'
           AND value ? 'initial_lives'
           AND value ? 'max_lives'
           AND (pg_temp.whole_int(value -> 'initial_lives')::text IS DISTINCT FROM (value -> 'initial_lives')::text
                OR pg_temp.whole_int(value -> 'max_lives')::text IS DISTINCT FROM (value -> 'max_lives')::text))
       OR (param_key IN ('PAR-04', 'PAR-05', 'PAR-06', 'PAR-08', 'PAR-10', 'PAR-11', 'PAR-13', 'PAR-16',
                         'PAR-17', 'PAR-18', 'PAR-19', 'PAR-20', 'PAR-22', 'PAR-23', 'PAR-24')
           AND pg_temp.whole_int(value)::text <> value::text)
    RETURNING param_key, value, version, updated_by, updated_at
)
INSERT INTO administration.global_parameter_history (param_key, value, version, reason, updated_by, updated_at)
SELECT param_key, value, version, 'Whole numbers stored as integers (issue #172)', updated_by, updated_at
FROM normalized;
