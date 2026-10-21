-- V43: Extend export_job formats (PDF, XLSX) and types (PARAMETERS_AUDIT, AI_CONSUMPTION_METRICS, STUDENTS_AT_RISK)

ALTER TABLE reporting.export_job
    DROP CONSTRAINT IF EXISTS ck_export_job_format;

ALTER TABLE reporting.export_job
    ADD CONSTRAINT ck_export_job_format CHECK (format IN ('CSV', 'PDF', 'XLSX'));

ALTER TABLE reporting.export_job
    DROP CONSTRAINT IF EXISTS ck_export_job_type;

ALTER TABLE reporting.export_job
    ADD CONSTRAINT ck_export_job_type CHECK (export_type IN (
        'COHORT_SUMMARY',
        'TEACHER_PANEL',
        'DYNAMIC_METRICS',
        'PARAMETERS_AUDIT',
        'AI_CONSUMPTION_METRICS',
        'STUDENTS_AT_RISK'
    ));

-- Scope change of backoffice_rls: V20 created this role for the reporting schema only
-- (the async export worker switches to it so the RLS policies apply). The PARAMETERS_AUDIT
-- export reads administration.global_parameter_history from that same worker, so the role
-- now also gets USAGE on administration and SELECT (read-only) on that single table.
-- No other administration table is exposed. V20 is intentionally left unchanged.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'backoffice_rls') THEN
        GRANT USAGE ON SCHEMA administration TO backoffice_rls;
        GRANT SELECT ON administration.global_parameter_history TO backoffice_rls;
    END IF;
EXCEPTION WHEN insufficient_privilege THEN
    RAISE WARNING 'Privileges on administration schema for backoffice_rls not granted (%);', SQLERRM;
END
$$;

