-- SHiNE DB v39: допускает временный opt-in на повторное использование email
-- для free-регистрации. По умолчанию это всё равно запрещено проверками runtime.
BEGIN;

ALTER TABLE free_registration_certificate
    DROP CONSTRAINT IF EXISTS free_registration_certificate_email_sha256_key;
CREATE INDEX IF NOT EXISTS idx_free_registration_email_sha256
    ON free_registration_certificate(email_sha256);

UPDATE db_schema_version SET schema_version = 39 WHERE id = 1;
COMMIT;
