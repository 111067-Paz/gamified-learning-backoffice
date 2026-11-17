\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '10s';
SET LOCAL statement_timeout = '60s';
-- Never accept silently filtered cross-tenant collision/reference checks.
SET LOCAL row_security = off;
SELECT set_config('backoffice.repair_batch', :'batch_id', true);
-- Shared by apply and rollback. Table lock also serializes ordinary ownership inserts.
SELECT pg_advisory_xact_lock(724318610181);
LOCK TABLE reporting.course_organization IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE reporting.course_organization_repair IN SHARE ROW EXCLUSIVE MODE;
LOCK TABLE reporting.ingested_event IN SHARE MODE;

DO $validate$
DECLARE
    batch UUID := current_setting('backoffice.repair_batch')::uuid;
    uuid_pattern CONSTANT TEXT := '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$';
    candidate RECORD;
    original reporting.course_organization%ROWTYPE;
    previous reporting.course_organization_repair%ROWTYPE;
    evidence_count BIGINT;
    reference_table RECORD;
    referenced BOOLEAN;
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = current_user AND (rolsuper OR rolbypassrls)) THEN
        RAISE EXCEPTION 'Reconciliation requires an explicitly authorized BYPASSRLS operator';
    END IF;
    IF row_security_active('reporting.ingested_event'::regclass) THEN
        RAISE EXCEPTION 'Use an authorized operator with unfiltered source-evidence visibility';
    END IF;
    IF EXISTS (SELECT FROM pg_temp.course_ownership_manifest
               GROUP BY correct_cohort_id HAVING count(DISTINCT organization_id) > 1) THEN
        RAISE EXCEPTION 'One replacement cohort cannot belong to multiple organizations';
    END IF;
    IF NOT EXISTS (SELECT FROM pg_temp.course_ownership_manifest) THEN
        RAISE EXCEPTION 'The approved manifest is empty';
    END IF;
    IF EXISTS (SELECT FROM pg_temp.course_ownership_manifest bad
               JOIN pg_temp.course_ownership_manifest replacement
                 ON bad.bad_course_id = replacement.correct_cohort_id) THEN
        RAISE EXCEPTION 'A replacement cohort cannot also be invalidated in this batch';
    END IF;
    -- A batch identity always names exactly the original set, never an incremental append.
    IF EXISTS (SELECT FROM reporting.course_organization_repair WHERE batch_id = batch)
       AND EXISTS (
           (SELECT bad_course_id FROM reporting.course_organization_repair WHERE batch_id = batch
            EXCEPT SELECT bad_course_id FROM pg_temp.course_ownership_manifest)
           UNION ALL
           (SELECT bad_course_id FROM pg_temp.course_ownership_manifest
            EXCEPT SELECT bad_course_id FROM reporting.course_organization_repair WHERE batch_id = batch)
       ) THEN
        RAISE EXCEPTION 'The batch was already used with a different candidate set';
    END IF;

    FOR candidate IN SELECT * FROM pg_temp.course_ownership_manifest ORDER BY bad_course_id LOOP
        IF NOT candidate.approved OR NOT candidate.courses_checked OR NOT candidate.references_checked
           OR candidate.bad_course_id !~ uuid_pattern OR candidate.correct_cohort_id !~ uuid_pattern
           OR candidate.bad_course_id = candidate.correct_cohort_id THEN
            RAISE EXCEPTION 'Candidate approval, authoritative checks or canonical identity are invalid';
        END IF;
        PERFORM set_config('app.current_organization', candidate.organization_id::text, true);
        PERFORM set_config('app.current_course', 'ALL', true);

        SELECT * INTO original FROM reporting.course_organization WHERE course_id = candidate.bad_course_id;
        IF NOT FOUND OR original.organization_id <> candidate.organization_id
           OR original.registered_at <> candidate.expected_registered_at THEN
            RAISE EXCEPTION 'Original ownership does not match the approved state';
        END IF;
        SELECT * INTO previous FROM reporting.course_organization_repair
        WHERE batch_id = batch AND bad_course_id = candidate.bad_course_id;
        IF FOUND THEN
            IF previous.organization_id <> candidate.organization_id
               OR previous.original_registered_at <> candidate.expected_registered_at
               OR previous.correct_cohort_id <> candidate.correct_cohort_id
               OR previous.source_event_id <> candidate.source_event_id
               OR previous.review_reference <> candidate.review_reference
               OR previous.restored_at IS NOT NULL
               OR original.invalidated_at IS DISTINCT FROM previous.applied_at
               OR original.invalidation_reason IS DISTINCT FROM 'ENROLLMENT_KEY_AS_COURSE' THEN
                RAISE EXCEPTION 'The batch was already used or the repaired state has diverged';
            END IF;
        ELSIF original.invalidated_at IS NOT NULL THEN
            RAISE EXCEPTION 'The original association is already invalidated by another operation';
        END IF;

        SELECT count(*) INTO evidence_count FROM reporting.ingested_event e
        WHERE e.event_id = candidate.source_event_id::text
          AND e.organization_id = candidate.organization_id
          AND e.topic = 'courses.events' AND e.source_team = 'T02'
          AND e.producer IN ('tema-02-cursos', 'tema-02-cursos-matricula')
          AND e.event_type IN ('STUDENT_ENROLLED', 'STUDENT_UNENROLLED')
          AND jsonb_typeof(e.payload -> 'enrollment_id') = 'string'
          AND jsonb_typeof(e.payload -> 'course_cohort_id') = 'string'
          AND e.payload ->> 'enrollment_id' = candidate.bad_course_id
          AND e.payload ->> 'course_cohort_id' = candidate.correct_cohort_id
          AND (NOT e.payload ? 'enrollmentId' OR e.payload ->> 'enrollmentId' = candidate.bad_course_id)
          AND (NOT e.payload ? 'courseCohortId' OR e.payload ->> 'courseCohortId' = candidate.correct_cohort_id);
        IF evidence_count <> 1 THEN
            RAISE EXCEPTION 'Exactly one matching trusted source event is required';
        END IF;
        IF EXISTS (
            SELECT FROM reporting.ingested_event e
            WHERE e.topic = 'courses.events' AND e.source_team = 'T02'
              AND e.producer IN ('tema-02-cursos', 'tema-02-cursos-matricula')
              AND e.event_type IN ('STUDENT_ENROLLED', 'STUDENT_UNENROLLED')
              AND e.payload ->> 'enrollment_id' = candidate.bad_course_id
              AND (e.organization_id IS DISTINCT FROM candidate.organization_id
                   OR e.payload ->> 'course_cohort_id' IS DISTINCT FROM candidate.correct_cohort_id)
        ) THEN
            RAISE EXCEPTION 'Conflicting enrollment evidence requires manual investigation';
        END IF;
        IF EXISTS (
            SELECT FROM reporting.ingested_event e
            WHERE e.topic = 'courses.events' AND e.source_team = 'T02'
              AND e.event_type NOT IN ('STUDENT_ENROLLED', 'STUDENT_UNENROLLED')
              AND (e.payload ->> 'course_cohort_id' = candidate.bad_course_id
                   OR e.payload ->> 'courseCohortId' = candidate.bad_course_id
                   OR e.payload ->> 'course_id' = candidate.bad_course_id
                   OR e.payload ->> 'courseId' = candidate.bad_course_id)
        ) THEN
            RAISE EXCEPTION 'The candidate has possible legitimate course-event evidence';
        END IF;
        -- Never reinterpret a read-model reference as permission to rewrite historical IDs.
        FOR reference_table IN
            SELECT c.table_schema, c.table_name FROM information_schema.columns c
            JOIN information_schema.tables t USING (table_schema, table_name)
            WHERE c.table_schema = 'reporting' AND c.column_name = 'course_id'
              AND c.table_name <> 'course_organization' AND t.table_type = 'BASE TABLE'
            ORDER BY c.table_schema, c.table_name
        LOOP
            EXECUTE format('LOCK TABLE %I.%I IN SHARE MODE',
                           reference_table.table_schema, reference_table.table_name);
            EXECUTE format('SELECT EXISTS (SELECT FROM %I.%I WHERE course_id::text = $1)',
                           reference_table.table_schema, reference_table.table_name)
                INTO referenced USING candidate.bad_course_id;
            IF referenced THEN
                RAISE EXCEPTION 'A reporting reference to the candidate requires separate manual repair';
            END IF;
        END LOOP;
        IF EXISTS (SELECT FROM reporting.course_organization c
                   WHERE c.course_id = candidate.correct_cohort_id
                     AND (c.organization_id <> candidate.organization_id OR c.invalidated_at IS NOT NULL)) THEN
            RAISE EXCEPTION 'The correct cohort association is conflicting or quarantined';
        END IF;
    END LOOP;
END
$validate$;

-- Validation of the entire set precedes all writes. A single failure rolls everything back.
INSERT INTO reporting.course_organization(course_id, organization_id)
SELECT correct_cohort_id, organization_id FROM pg_temp.course_ownership_manifest
ON CONFLICT (course_id) DO NOTHING;

DO $verify_replacements$
BEGIN
    IF EXISTS (SELECT FROM pg_temp.course_ownership_manifest m
               LEFT JOIN reporting.course_organization c ON c.course_id = m.correct_cohort_id
               WHERE c.course_id IS NULL OR c.organization_id <> m.organization_id
                  OR c.invalidated_at IS NOT NULL) THEN
        RAISE EXCEPTION 'Correct cohort ownership could not be established for the whole batch';
    END IF;
END
$verify_replacements$;

INSERT INTO reporting.course_organization_repair(
    batch_id, bad_course_id, organization_id, original_registered_at,
    correct_cohort_id, source_event_id, review_reference, applied_at, applied_by)
SELECT current_setting('backoffice.repair_batch')::uuid, m.bad_course_id, m.organization_id,
       m.expected_registered_at, m.correct_cohort_id, m.source_event_id,
       m.review_reference, transaction_timestamp(), session_user
FROM pg_temp.course_ownership_manifest m
ON CONFLICT (batch_id, bad_course_id) DO NOTHING;

UPDATE reporting.course_organization c
SET invalidated_at = j.applied_at, invalidation_reason = 'ENROLLMENT_KEY_AS_COURSE'
FROM reporting.course_organization_repair j
WHERE j.batch_id = current_setting('backoffice.repair_batch')::uuid
  AND c.course_id = j.bad_course_id AND c.invalidated_at IS NULL;

SELECT batch_id, bad_course_id, correct_cohort_id, applied_at
FROM reporting.course_organization_repair
WHERE batch_id = current_setting('backoffice.repair_batch')::uuid ORDER BY bad_course_id;
COMMIT;
