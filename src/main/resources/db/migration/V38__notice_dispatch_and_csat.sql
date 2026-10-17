-- V38: avisos manuales (recordatorios pedagogicos) y su trazabilidad.
-- Tarea S3-31 (Team Member 04). El aviso es idempotente: la clave unica evita duplicar
-- el registro y, por lo tanto, el evento de Outbox asociado.
-- Nota: Deja preparado el esquema para la correlacion con encuestas CSAT en sprints posteriores.

CREATE TABLE IF NOT EXISTS reporting.notice_dispatch (
    id              UUID         PRIMARY KEY,
    idempotency_key VARCHAR(200) NOT NULL,
    course_id       VARCHAR(64)  NOT NULL,
    student_id      UUID         NOT NULL,
    reason          VARCHAR(500) NOT NULL,
    requested_by    VARCHAR(64)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_notice_dispatch_idempotency UNIQUE (idempotency_key)
);

CREATE INDEX IF NOT EXISTS ix_notice_dispatch_course_student
    ON reporting.notice_dispatch (course_id, student_id);

COMMENT ON TABLE reporting.notice_dispatch IS
    'Avisos manuales enviados por un docente/ADMIN a un alumno de una cohorte (S3-31).';
