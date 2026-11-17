\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
SET LOCAL row_security = off;
SELECT set_config('backoffice.repair_batch', :'batch_id', true);
SELECT pg_advisory_xact_lock(724318610181);
LOCK TABLE reporting.course_organization IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE reporting.course_organization_repair IN SHARE ROW EXCLUSIVE MODE;

DO $validate$
DECLARE
    batch UUID := current_setting('backoffice.repair_batch')::uuid;
    repair RECORD;
    original reporting.course_organization%ROWTYPE;
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = current_user AND (rolsuper OR rolbypassrls)) THEN
        RAISE EXCEPTION 'Reconciliation requires an explicitly authorized BYPASSRLS operator';
    END IF;
    IF NOT EXISTS (SELECT FROM reporting.course_organization_repair WHERE batch_id = batch) THEN
        RAISE EXCEPTION 'The repair batch does not exist';
    END IF;
    FOR repair IN SELECT * FROM reporting.course_organization_repair WHERE batch_id = batch LOOP
        SELECT * INTO original FROM reporting.course_organization WHERE course_id = repair.bad_course_id;
        IF NOT FOUND OR original.organization_id <> repair.organization_id
           OR original.registered_at <> repair.original_registered_at THEN
            RAISE EXCEPTION 'Original ownership changed after the selected repair';
        END IF;
        IF repair.restored_at IS NOT NULL THEN
            IF original.invalidated_at IS NOT NULL OR original.invalidation_reason IS NOT NULL THEN
                RAISE EXCEPTION 'The restored association was changed by a later operation';
            END IF;
        ELSIF original.invalidated_at IS DISTINCT FROM repair.applied_at
           OR original.invalidation_reason IS DISTINCT FROM 'ENROLLMENT_KEY_AS_COURSE' THEN
            RAISE EXCEPTION 'Invalidation state changed after the selected repair';
        END IF;
    END LOOP;
END
$validate$;

UPDATE reporting.course_organization c
SET invalidated_at = NULL, invalidation_reason = NULL
FROM reporting.course_organization_repair j
WHERE j.batch_id = current_setting('backoffice.repair_batch')::uuid
  AND c.course_id = j.bad_course_id AND j.restored_at IS NULL;

UPDATE reporting.course_organization_repair
SET restored_at = transaction_timestamp(), restored_by = session_user
WHERE batch_id = current_setting('backoffice.repair_batch')::uuid AND restored_at IS NULL;

SELECT batch_id, bad_course_id, restored_at FROM reporting.course_organization_repair
WHERE batch_id = current_setting('backoffice.repair_batch')::uuid ORDER BY bad_course_id;
-- Correct cohort ownership is intentionally retained. No historical table is rewritten.
COMMIT;
