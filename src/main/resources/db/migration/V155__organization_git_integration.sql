-- V155__organization_git_integration.sql
-- GitHub App integration scoped by AulaQuest organization (issue #199 follow-up).
-- The previous singleton rows are not invented a tenant: only the exact legacy
-- integration authorized by the rollout is mapped to TUP. Legacy flows and
-- idempotency keys are archived intact, without assigning a tenant or a
-- fabricated consumed_at.

-- 1. One integration per organization.
ALTER TABLE administration.git_integration
    ADD COLUMN IF NOT EXISTS organization_id UUID;

UPDATE administration.git_integration
SET organization_id = '00000000-0000-4000-8000-000000000001'
WHERE organization = 'Plataforma-Unificada-TPI'
  AND installation_id = 176609885
  AND scope = 'GLOBAL_REPOSITORY';

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM administration.git_integration WHERE organization_id IS NULL) THEN
        RAISE EXCEPTION 'administration.git_integration has a legacy row that is not mapped to an explicit organization; refusing to assign a tenant';
    END IF;
END
$$;

ALTER TABLE administration.git_integration
    ALTER COLUMN organization_id SET NOT NULL;

ALTER TABLE administration.git_integration
    DROP CONSTRAINT IF EXISTS uq_git_integration_scope;
ALTER TABLE administration.git_integration
    DROP CONSTRAINT IF EXISTS ck_git_integration_scope;
ALTER TABLE administration.git_integration
    DROP COLUMN IF EXISTS scope;

ALTER TABLE administration.git_integration
    ADD CONSTRAINT uq_git_integration_organization_id UNIQUE (organization_id);

COMMENT ON TABLE administration.git_integration
    IS 'Git integration per organization; one row per organization, no secrets';
COMMENT ON COLUMN administration.git_integration.organization_id
    IS 'AulaQuest organization UUID owned by Users; never a default or a fallback tenant';

-- 2. Active installation flows, per organization. The previous table is kept as
--    history exactly as it was: no tenant is assigned and no pending row is
--    marked consumed, so a legacy state can never pretend to be a success.
ALTER TABLE administration.git_installation_flow
    RENAME TO git_installation_flow_legacy;

COMMENT ON TABLE administration.git_installation_flow_legacy
    IS 'Archived pre-V155 installation flows; kept as history without an assigned tenant';

CREATE TABLE administration.git_installation_flow (
    id                          UUID         NOT NULL,
    organization_id             UUID         NOT NULL,
    state_hash                  VARCHAR(64)  NOT NULL,
    requested_by                VARCHAR(100),
    expires_at                  TIMESTAMP WITH TIME ZONE NOT NULL,
    consumed_at                 TIMESTAMP WITH TIME ZONE,
    installation_id             BIGINT,
    verification_installation_id BIGINT,
    return_path                 VARCHAR(512),
    CONSTRAINT pk_git_installation_flow PRIMARY KEY (id),
    CONSTRAINT uq_git_installation_flow_organization_state_hash UNIQUE (state_hash),
    CONSTRAINT ck_git_installation_flow_active_verification_id
        CHECK (verification_installation_id IS NULL OR verification_installation_id > 0),
    CONSTRAINT ck_git_installation_flow_active_return_path CHECK (
        return_path IS NULL OR return_path ~ '^/o/[a-z0-9][a-z0-9-]{0,62}/admin/git-integration$')
);

COMMENT ON TABLE administration.git_installation_flow
    IS 'Active installation flows scoped by organization; only the state hash is persisted';
COMMENT ON COLUMN administration.git_installation_flow.organization_id
    IS 'Organization that owns the flow, derived from the trusted Gateway context when it starts';
COMMENT ON COLUMN administration.git_installation_flow.return_path
    IS 'Validated relative frontend path used only for navigation after the callback';

CREATE UNIQUE INDEX uq_git_installation_flow_organization_pending
    ON administration.git_installation_flow (organization_id)
    WHERE consumed_at IS NULL;

CREATE INDEX idx_git_installation_flow_organization_expires_at
    ON administration.git_installation_flow (expires_at);

-- 3. Idempotency-Key scoped by organization. The previous keys are archived:
--    reusing one across tenants would leak a response, so they are not migrated.
ALTER TABLE administration.git_integration_idempotency
    RENAME TO git_integration_idempotency_legacy;

COMMENT ON TABLE administration.git_integration_idempotency_legacy
    IS 'Archived pre-V155 idempotency keys; invalidated as responses because they have no tenant';

CREATE TABLE administration.git_integration_idempotency (
    organization_id UUID         NOT NULL,
    id              VARCHAR(200) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_git_integration_idempotency PRIMARY KEY (organization_id, id)
);

COMMENT ON TABLE administration.git_integration_idempotency
    IS 'Idempotency-Key of the Git integration PUT, unique per organization';
