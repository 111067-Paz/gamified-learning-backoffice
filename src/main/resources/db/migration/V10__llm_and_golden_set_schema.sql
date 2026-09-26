-- MVP Sprint 1 · S3 shared contracts: schema of the LLM governance and golden set features.
-- It is created by one PR so every slice (S4 providers, S5 models, S6 runs, S8 cases) builds
-- its own entities on top of the same tables without depending on another slice's code.
-- Cross-slice references are plain foreign keys; the JPA entities map them as UUID columns.

CREATE SCHEMA IF NOT EXISTS administration;

-- S4: LLM providers. The API key is only stored encrypted (AES-GCM) plus its last 4 characters.
CREATE TABLE administration.llm_provider (
    id                  UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    name                VARCHAR(60)   NOT NULL UNIQUE,
    base_url            VARCHAR(255),
    api_key_ciphertext  TEXT          NOT NULL,
    api_key_last4       VARCHAR(4)    NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    created_by          VARCHAR(100),
    created_at          TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at          TIMESTAMP,
    version             INTEGER       NOT NULL DEFAULT 0
);

-- S5: LLM models. The single ACTIVE model per function is enforced by the service layer.
CREATE TABLE administration.llm_model (
    id             UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    provider_id    UUID           NOT NULL REFERENCES administration.llm_provider (id),
    model_name     VARCHAR(100)   NOT NULL,
    model_version  VARCHAR(50)    NOT NULL,
    llm_function   VARCHAR(20)    NOT NULL,
    temperature    NUMERIC(3, 2)  NOT NULL,
    max_tokens     INTEGER        NOT NULL,
    status         VARCHAR(20)    NOT NULL,
    created_by     VARCHAR(100),
    created_at     TIMESTAMP      NOT NULL DEFAULT now(),
    updated_at     TIMESTAMP,
    version        INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT uk_llm_model_provider_name_version_function
        UNIQUE (provider_id, model_name, model_version, llm_function)
);

CREATE INDEX idx_llm_model_function_status
    ON administration.llm_model (llm_function, status);

-- S8: reference cases of the golden set defined by the teaching staff.
CREATE TABLE administration.golden_set_case (
    id                UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    code              VARCHAR(30)    NOT NULL UNIQUE,
    prompt            TEXT           NOT NULL,
    reference_answer  TEXT,
    reference_score   NUMERIC(5, 2)  NOT NULL,
    dimension         VARCHAR(50),
    active            BOOLEAN        NOT NULL DEFAULT TRUE,
    created_by        VARCHAR(100),
    created_at        TIMESTAMP      NOT NULL DEFAULT now(),
    CONSTRAINT ck_golden_set_case_reference_score
        CHECK (reference_score >= 0 AND reference_score <= 100)
);

-- S6: one review run of a model against the golden set, with the PAR-14 tolerance used.
CREATE TABLE administration.golden_set_run (
    id                   UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    model_id             UUID           NOT NULL REFERENCES administration.llm_model (id),
    run_type             VARCHAR(20)    NOT NULL,
    mean_absolute_error  NUMERIC(6, 2),
    max_case_error       NUMERIC(6, 2),
    tolerance_average    NUMERIC(6, 2),
    tolerance_dimension  NUMERIC(6, 2),
    par14_version        INTEGER,
    verdict              VARCHAR(30)    NOT NULL,
    cases_evaluated      INTEGER        NOT NULL,
    executed_by          VARCHAR(100),
    executed_at          TIMESTAMP      NOT NULL DEFAULT now()
);

CREATE INDEX idx_golden_set_run_model_executed_at
    ON administration.golden_set_run (model_id, executed_at);

-- S6: per-case result of a run.
CREATE TABLE administration.golden_set_run_result (
    id               UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    run_id           UUID           NOT NULL REFERENCES administration.golden_set_run (id),
    case_id          UUID           NOT NULL REFERENCES administration.golden_set_case (id),
    model_score      NUMERIC(5, 2)  NOT NULL,
    reference_score  NUMERIC(5, 2)  NOT NULL,
    absolute_error   NUMERIC(6, 2)  NOT NULL
);

CREATE INDEX idx_golden_set_run_result_run
    ON administration.golden_set_run_result (run_id);
