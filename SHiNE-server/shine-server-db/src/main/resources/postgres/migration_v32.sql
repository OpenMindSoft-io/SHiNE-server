-- Поиск публичных каналов и отображаемых имён (SHiNE DB v32).
BEGIN;
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX IF NOT EXISTS idx_channel_names_search_display
    ON channel_names_state USING gin ((replace(lower(display_name), 'ё', 'е')) gin_trgm_ops)
    WHERE channel_type_code = 1 AND NOT is_deleted;
CREATE INDEX IF NOT EXISTS idx_channel_names_search_slug
    ON channel_names_state USING gin ((replace(lower(slug), 'ё', 'е')) gin_trgm_ops)
    WHERE channel_type_code = 1 AND NOT is_deleted;
CREATE INDEX IF NOT EXISTS idx_channel_names_search_owner
    ON channel_names_state USING gin ((replace(lower(owner_login), 'ё', 'е')) gin_trgm_ops)
    WHERE channel_type_code = 1 AND NOT is_deleted;
CREATE INDEX IF NOT EXISTS idx_user_profile_search_name
    ON user_profile_state USING gin ((replace(lower(coalesce(first_name, '') || ' ' || coalesce(last_name, '')), 'ё', 'е')) gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_user_profile_search_name_reverse
    ON user_profile_state USING gin ((replace(lower(coalesce(last_name, '') || ' ' || coalesce(first_name, '')), 'ё', 'е')) gin_trgm_ops);
UPDATE db_schema_version SET schema_version = 32,
    updated_at_ms = CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT) WHERE id = 1;
COMMIT;
