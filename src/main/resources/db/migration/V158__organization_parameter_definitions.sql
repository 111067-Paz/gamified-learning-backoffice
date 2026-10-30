-- V158: Add organization-owned parameter definitions and remove the global PAR-26 value.
-- Requested by the organization-scoped parameter work (P4); existing platform definitions retain PLATFORM scope.

ALTER TABLE administration.parameter_definition
    ADD COLUMN IF NOT EXISTS scope VARCHAR(20) NOT NULL DEFAULT 'PLATFORM';

ALTER TABLE administration.parameter_definition
    DROP CONSTRAINT IF EXISTS ck_parameter_definition_scope;

ALTER TABLE administration.parameter_definition
    ADD CONSTRAINT ck_parameter_definition_scope CHECK (scope IN ('PLATFORM', 'ORGANIZATION'));

ALTER TABLE administration.parameter_capability
    ADD COLUMN IF NOT EXISTS scope VARCHAR(20) NOT NULL DEFAULT 'ORGANIZATION';

ALTER TABLE administration.parameter_capability
    DROP CONSTRAINT IF EXISTS ck_parameter_capability_scope;

ALTER TABLE administration.parameter_capability
    ADD CONSTRAINT ck_parameter_capability_scope CHECK (scope IN ('PLATFORM', 'ORGANIZATION'));

CREATE TABLE IF NOT EXISTS administration.organization_parameter_definition (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id UUID NOT NULL,
    param_key VARCHAR(50) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    owner_microservice VARCHAR(50) NOT NULL,
    parameter_type VARCHAR(20) NOT NULL,
    value_type VARCHAR(20) NOT NULL,
    validation_rules JSONB,
    default_value JSONB NOT NULL,
    status VARCHAR(20) NOT NULL,
    origin VARCHAR(20) NOT NULL,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    created_by VARCHAR(100) NOT NULL,
    CONSTRAINT uq_organization_parameter_definition_org_key UNIQUE (organization_id, param_key),
    CONSTRAINT ck_organization_parameter_definition_type CHECK (parameter_type IN ('COURSE', 'SYSTEM')),
    CONSTRAINT ck_organization_parameter_definition_value_type
        CHECK (value_type IN ('INTEGER', 'DECIMAL', 'BOOLEAN', 'STRING', 'OBJECT', 'ARRAY')),
    CONSTRAINT ck_organization_parameter_definition_status CHECK (status IN ('ACTIVE', 'DEPRECATED')),
    CONSTRAINT ck_organization_parameter_definition_origin CHECK (origin IN ('DECLARED', 'MANUAL')),
    CONSTRAINT ck_organization_parameter_definition_key CHECK (
        param_key ~ '^[a-zA-Z0-9_.-]+$' AND param_key NOT LIKE 'PAR-%' AND param_key NOT LIKE 'SYS-%'
    )
);

CREATE INDEX IF NOT EXISTS idx_organization_parameter_definition_org_type
    ON administration.organization_parameter_definition (organization_id, parameter_type, param_key);

COMMENT ON TABLE administration.organization_parameter_definition IS
    'Organization-owned parameter metadata. Values and immutable changes are stored in organization_parameter tables.';
COMMENT ON COLUMN administration.organization_parameter_definition.organization_id IS
    'Organization resolved from the trusted Gateway context.';
COMMENT ON COLUMN administration.organization_parameter_definition.param_key IS
    'Declared capability key or organization-owned org.* key.';

-- Existing organization values can now refer either to a platform definition or an organization-owned definition.
ALTER TABLE administration.organization_parameter
    DROP CONSTRAINT IF EXISTS fk_organization_parameter_definition;

ALTER TABLE administration.organization_parameter_history
    DROP CONSTRAINT IF EXISTS fk_organization_parameter_history_definition;

-- PAR-26 has schema metadata but no platform value. Each organization gets an explicit override from
-- ORGANIZATION_CREATED or SYS-06; the absence of an override means unrestricted ([]).
UPDATE administration.parameter_definition
SET default_value = '[]'::jsonb,
    validation_rules = '{"type":"array","min_items":0,"rule":"email_domains"}'::jsonb
WHERE param_key = 'PAR-26';

DELETE FROM administration.global_parameter
WHERE param_key = 'PAR-26';
