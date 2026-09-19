-- Inicialización de esquemas lógicos para PostgreSQL (Backoffice Mono-módulo)
-- Tarea I0b (Luciano Paz)

CREATE SCHEMA IF NOT EXISTS administration;
CREATE SCHEMA IF NOT EXISTS reporting;

-- Conceder permisos al usuario postgres sobre los esquemas
GRANT ALL ON SCHEMA administration TO postgres;
GRANT ALL ON SCHEMA reporting TO postgres;
