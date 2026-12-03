-- Esquema de la base de datos del proyecto.
-- Se ejecuta como administrador (postgres).
-- El usuario sensores_app se crea antes, con su contraseña, que NO va en el repo:
--   CREATE USER sensores_app WITH PASSWORD '...';

CREATE DATABASE sensores OWNER sensores_app;
\c sensores

CREATE TABLE lecturas (
  id bigserial PRIMARY KEY,
  ts timestamptz NOT NULL DEFAULT now(),
  topic text NOT NULL,
  payload jsonb NOT NULL
);

CREATE INDEX ON lecturas (topic, ts DESC);

GRANT SELECT, INSERT ON lecturas TO sensores_app;
GRANT USAGE, SELECT ON SEQUENCE lecturas_id_seq TO sensores_app;
