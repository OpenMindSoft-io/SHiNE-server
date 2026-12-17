-- SHiNE DB v40: код валюты и актуализация стоимости namespace.
-- Исторический namespace 1.0 не содержит currency_code и означает SOL (код 1).
BEGIN;
ALTER TABLE shine_namespace_current
    ADD COLUMN currency_code SMALLINT NOT NULL DEFAULT 1
    CHECK (currency_code = 1);
UPDATE db_schema_version SET schema_version = 40 WHERE id = 1;
COMMIT;
