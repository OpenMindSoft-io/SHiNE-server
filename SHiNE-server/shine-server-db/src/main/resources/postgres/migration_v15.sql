BEGIN;

CREATE OR REPLACE FUNCTION shine_channel_names_state_stats_ai()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    now_ms BIGINT;
    public_subscribers_count INTEGER;
BEGIN
    now_ms := CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT);

    IF NEW.owner_login IS NULL OR btrim(NEW.owner_login) = '' THEN
        RETURN NEW;
    END IF;

    IF NEW.channel_type_code = 1 THEN
        IF EXISTS (
            SELECT 1
            FROM solana_user_pda_current su
            WHERE su.login = NEW.owner_login
        ) THEN
            INSERT INTO user_stats_state (
                login,
                owned_public_channels_count,
                following_users_count,
                following_channels_count,
                close_friends_count,
                updated_at_ms
            ) VALUES (
                NEW.owner_login,
                1,
                0,
                0,
                0,
                now_ms
            )
            ON CONFLICT (login) DO UPDATE SET
                owned_public_channels_count = user_stats_state.owned_public_channels_count + 1,
                updated_at_ms = EXCLUDED.updated_at_ms;
        END IF;

        SELECT COUNT(*)::INTEGER
        INTO public_subscribers_count
        FROM connections_state cs
        JOIN channel_names_state cn
          ON cn.owner_bch_name = cs.to_bch_name
         AND cn.channel_root_block_number = cs.to_block_number
         AND cn.channel_root_block_hash = cs.to_block_hash
        WHERE cs.rel_type = 30
          AND cn.owner_bch_name = NEW.owner_bch_name
          AND cn.channel_root_block_number = NEW.channel_root_block_number
          AND cn.channel_root_block_hash = NEW.channel_root_block_hash
          AND cn.channel_type_code = 1;

        INSERT INTO channel_stats_state (
            owner_bch_name,
            channel_root_block_number,
            channel_root_block_hash,
            owner_login,
            channel_type_code,
            subscribers_count,
            updated_at_ms
        ) VALUES (
            NEW.owner_bch_name,
            NEW.channel_root_block_number,
            NEW.channel_root_block_hash,
            NEW.owner_login,
            NEW.channel_type_code,
            COALESCE(public_subscribers_count, 0),
            now_ms
        )
        ON CONFLICT (owner_bch_name, channel_root_block_number, channel_root_block_hash) DO UPDATE SET
            owner_login = EXCLUDED.owner_login,
            channel_type_code = EXCLUDED.channel_type_code,
            subscribers_count = EXCLUDED.subscribers_count,
            updated_at_ms = EXCLUDED.updated_at_ms;
    ELSE
        WITH pending AS (
            SELECT cs.login, COUNT(*)::INTEGER AS cnt
            FROM connections_state cs
            WHERE cs.rel_type = 30
              AND cs.to_bch_name = NEW.owner_bch_name
              AND cs.to_block_number = NEW.channel_root_block_number
              AND cs.to_block_hash = NEW.channel_root_block_hash
            GROUP BY cs.login
        )
        UPDATE user_stats_state us
        SET following_channels_count = GREATEST(0, us.following_channels_count - pending.cnt),
            updated_at_ms = now_ms
        FROM pending
        WHERE us.login = pending.login;
    END IF;

    RETURN NEW;
END;
$$;

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 15, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
