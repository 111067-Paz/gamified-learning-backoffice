-- V158 (H-10, Taiga #13202): persist the first observed breach of a threshold that requires a
-- sustained duration. One window per threshold and course; it is cleared when the indicator
-- recovers and restarted when the threshold changes. As in V150 and V154 the organization has no
-- default and no backfill: the evaluator copies it from the threshold, so a write without
-- organization fails instead of landing in another tenant.
CREATE TABLE IF NOT EXISTS reporting.alert_breach (
    id UUID CONSTRAINT pk_alert_breach PRIMARY KEY,
    organization_id UUID NOT NULL,
    threshold_id UUID NOT NULL,
    course_id VARCHAR(64),
    breach_since TIMESTAMPTZ NOT NULL,
    threshold_updated_at TIMESTAMPTZ,
    CONSTRAINT fk_alert_breach_threshold FOREIGN KEY (threshold_id)
        REFERENCES reporting.alert_threshold(id) ON DELETE CASCADE,
    CONSTRAINT uk_alert_breach_threshold_course UNIQUE NULLS NOT DISTINCT (threshold_id, course_id),
    CONSTRAINT ck_alert_breach_course_not_scope_marker CHECK (course_id IS NULL OR course_id <> 'ALL'),
    CONSTRAINT ck_alert_breach_course_not_blank CHECK (course_id IS NULL OR btrim(course_id) <> '')
);

CREATE INDEX IF NOT EXISTS idx_alert_breach_organization
    ON reporting.alert_breach (organization_id);

COMMENT ON TABLE reporting.alert_breach IS
    'First observed sustained threshold breach per course; cleared on recovery or reconfiguration.';
COMMENT ON COLUMN reporting.alert_breach.organization_id IS
    'Organization of the observed threshold, copied from reporting.alert_threshold.';
COMMENT ON COLUMN reporting.alert_breach.breach_since IS
    'UTC time of the first observed breach, never a retroactive estimate.';
COMMENT ON COLUMN reporting.alert_breach.threshold_updated_at IS
    'Threshold configuration version; a change restarts the observed duration.';

ALTER TABLE reporting.alert_breach ENABLE ROW LEVEL SECURITY;
ALTER TABLE reporting.alert_breach FORCE ROW LEVEL SECURITY;
CREATE POLICY alert_breach_by_organization_course ON reporting.alert_breach
    USING (current_setting('app.current_organization', true) = 'SYSTEM'
           OR (current_setting('app.current_organization', true) = organization_id::text
           AND (course_id IS NULL
                OR current_setting('app.current_course', true) = 'ALL'
                OR current_setting('app.current_course', true) = course_id)))
    WITH CHECK (current_setting('app.current_organization', true) = 'SYSTEM'
                OR (current_setting('app.current_organization', true) = organization_id::text
                AND (course_id IS NULL
                     OR current_setting('app.current_course', true) = 'ALL'
                     OR current_setting('app.current_course', true) = course_id)));

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'backoffice_rls') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON reporting.alert_breach TO backoffice_rls;
    ELSE
        RAISE WARNING 'Role backoffice_rls is missing; grant SELECT, INSERT, UPDATE, DELETE on reporting.alert_breach after creating the configured RLS role.';
    END IF;
EXCEPTION WHEN insufficient_privilege THEN
    RAISE WARNING 'Grant for backoffice_rls not applied (%). Sustained alerts will fail until it is applied manually: GRANT SELECT, INSERT, UPDATE, DELETE ON reporting.alert_breach TO backoffice_rls;', SQLERRM;
END
$$;
