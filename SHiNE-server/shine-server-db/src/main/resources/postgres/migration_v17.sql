BEGIN;

-- Add active FRIEND 14/15 and OFFICIAL_ACCOUNT confirmation 80/81 to connection state.
-- Legacy 60/61 remain accepted at protocol level; this migration does not reinterpret existing rows.

CREATE OR REPLACE FUNCTION shine_blocks_connection_state_ai()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
DECLARE
    resolved_login TEXT;
    positive_rel_type INTEGER;
    existed_before BOOLEAN;
    target_channel_type INTEGER;
BEGIN
    IF NEW.msg_type <> 3 THEN
        RETURN NEW;
    END IF;

    resolved_login := shine_resolve_login(NEW.to_login, NEW.to_bch_name);

    IF NEW.msg_sub_type IN (10, 14, 20, 30, 40, 50, 52, 54, 60, 70, 74, 80) THEN
        IF resolved_login IS NULL OR NEW.to_bch_name IS NULL THEN
            RETURN NEW;
        END IF;

        SELECT EXISTS (
            SELECT 1
            FROM connections_state
            WHERE login = NEW.login
              AND rel_type = NEW.msg_sub_type
              AND to_login = resolved_login
              AND to_bch_name = NEW.to_bch_name
              AND to_block_number = COALESCE(NEW.to_block_number, 0)
              AND to_block_hash = COALESCE(NEW.to_block_hash, decode(repeat('00', 32), 'hex'))
        )
        INTO existed_before;

        IF NOT existed_before THEN
            IF NEW.msg_sub_type = 10 THEN
                INSERT INTO user_stats_state (
                    login,
                    owned_public_channels_count,
                    following_users_count,
                    following_channels_count,
                    close_friends_count,
                    updated_at_ms
                ) VALUES (
                    NEW.login,
                    0,
                    0,
                    0,
                    1,
                    CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                )
                ON CONFLICT (login) DO UPDATE SET
                    close_friends_count = user_stats_state.close_friends_count + 1,
                    updated_at_ms = EXCLUDED.updated_at_ms;
            ELSIF NEW.msg_sub_type = 30 THEN
                IF NEW.to_block_number IS NULL THEN
                    INSERT INTO user_stats_state (
                        login,
                        owned_public_channels_count,
                        following_users_count,
                        following_channels_count,
                        close_friends_count,
                        updated_at_ms
                    ) VALUES (
                        NEW.login,
                        0,
                        0,
                        1,
                        0,
                        CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                    )
                    ON CONFLICT (login) DO UPDATE SET
                        following_channels_count = user_stats_state.following_channels_count + 1,
                        updated_at_ms = EXCLUDED.updated_at_ms;
                ELSIF NEW.to_block_number = 0 THEN
                    INSERT INTO user_stats_state (
                        login,
                        owned_public_channels_count,
                        following_users_count,
                        following_channels_count,
                        close_friends_count,
                        updated_at_ms
                    ) VALUES (
                        NEW.login,
                        0,
                        1,
                        0,
                        0,
                        CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                    )
                    ON CONFLICT (login) DO UPDATE SET
                        following_users_count = user_stats_state.following_users_count + 1,
                        updated_at_ms = EXCLUDED.updated_at_ms;
                ELSE
                    SELECT cn.channel_type_code
                    INTO target_channel_type
                    FROM channel_names_state cn
                    WHERE cn.owner_bch_name = NEW.to_bch_name
                      AND cn.channel_root_block_number = NEW.to_block_number
                      AND cn.channel_root_block_hash = NEW.to_block_hash
                    LIMIT 1;

                    IF target_channel_type = 1 THEN
                        INSERT INTO user_stats_state (
                            login,
                            owned_public_channels_count,
                            following_users_count,
                            following_channels_count,
                            close_friends_count,
                            updated_at_ms
                        ) VALUES (
                            NEW.login,
                            0,
                            0,
                            1,
                            0,
                            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                        )
                        ON CONFLICT (login) DO UPDATE SET
                            following_channels_count = user_stats_state.following_channels_count + 1,
                            updated_at_ms = EXCLUDED.updated_at_ms;

                        INSERT INTO channel_stats_state (
                            owner_bch_name,
                            channel_root_block_number,
                            channel_root_block_hash,
                            owner_login,
                            channel_type_code,
                            subscribers_count,
                            updated_at_ms
                        ) VALUES (
                            NEW.to_bch_name,
                            NEW.to_block_number,
                            NEW.to_block_hash,
                            resolved_login,
                            target_channel_type,
                            1,
                            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                        )
                        ON CONFLICT (owner_bch_name, channel_root_block_number, channel_root_block_hash) DO UPDATE SET
                            owner_login = EXCLUDED.owner_login,
                            channel_type_code = EXCLUDED.channel_type_code,
                            subscribers_count = channel_stats_state.subscribers_count + 1,
                            updated_at_ms = EXCLUDED.updated_at_ms;
                    ELSIF target_channel_type IS NULL THEN
                        INSERT INTO user_stats_state (
                            login,
                            owned_public_channels_count,
                            following_users_count,
                            following_channels_count,
                            close_friends_count,
                            updated_at_ms
                        ) VALUES (
                            NEW.login,
                            0,
                            0,
                            1,
                            0,
                            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                        )
                        ON CONFLICT (login) DO UPDATE SET
                            following_channels_count = user_stats_state.following_channels_count + 1,
                            updated_at_ms = EXCLUDED.updated_at_ms;
                    END IF;
                END IF;
            END IF;
        END IF;

        DELETE FROM connections_state
        WHERE login = NEW.login
          AND rel_type = NEW.msg_sub_type
          AND to_login = resolved_login
          AND to_bch_name = NEW.to_bch_name
          AND to_block_number = COALESCE(NEW.to_block_number, 0)
          AND to_block_hash = COALESCE(NEW.to_block_hash, decode(repeat('00', 32), 'hex'));

        INSERT INTO connections_state (
            login, rel_type, to_login, to_bch_name, to_block_number, to_block_hash
        ) VALUES (
            NEW.login,
            NEW.msg_sub_type,
            resolved_login,
            NEW.to_bch_name,
            COALESCE(NEW.to_block_number, 0),
            COALESCE(NEW.to_block_hash, decode(repeat('00', 32), 'hex'))
        );

        RETURN NEW;
    END IF;

    positive_rel_type := CASE NEW.msg_sub_type
        WHEN 11 THEN 10
        WHEN 15 THEN 14
        WHEN 21 THEN 20
        WHEN 31 THEN 30
        WHEN 41 THEN 40
        WHEN 51 THEN 50
        WHEN 53 THEN 52
        WHEN 55 THEN 54
        WHEN 61 THEN 60
        WHEN 71 THEN 70
        WHEN 75 THEN 74
        WHEN 81 THEN 80
        ELSE NULL
    END;

    IF positive_rel_type IS NULL OR resolved_login IS NULL THEN
        RETURN NEW;
    END IF;

    SELECT EXISTS (
        SELECT 1
        FROM connections_state
        WHERE login = NEW.login
          AND rel_type = positive_rel_type
          AND to_login = resolved_login
          AND to_bch_name = NEW.to_bch_name
          AND to_block_number = COALESCE(NEW.to_block_number, 0)
          AND to_block_hash = COALESCE(NEW.to_block_hash, decode(repeat('00', 32), 'hex'))
    )
    INTO existed_before;

    IF NOT existed_before THEN
        RETURN NEW;
    END IF;

    IF positive_rel_type = 10 THEN
        INSERT INTO user_stats_state (
            login,
            owned_public_channels_count,
            following_users_count,
            following_channels_count,
            close_friends_count,
            updated_at_ms
        ) VALUES (
            NEW.login,
            0,
            0,
            0,
            0,
            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
        )
        ON CONFLICT (login) DO UPDATE SET
            close_friends_count = GREATEST(0, user_stats_state.close_friends_count - 1),
            updated_at_ms = EXCLUDED.updated_at_ms;
    ELSIF positive_rel_type = 30 THEN
        IF NEW.to_block_number IS NULL THEN
            INSERT INTO user_stats_state (
                login,
                owned_public_channels_count,
                following_users_count,
                following_channels_count,
                close_friends_count,
                updated_at_ms
        ) VALUES (
            NEW.login,
            0,
            0,
            0,
            0,
            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
        )
            ON CONFLICT (login) DO UPDATE SET
                following_channels_count = GREATEST(0, user_stats_state.following_channels_count - 1),
                updated_at_ms = EXCLUDED.updated_at_ms;
        ELSIF NEW.to_block_number = 0 THEN
            INSERT INTO user_stats_state (
                login,
                owned_public_channels_count,
                following_users_count,
                following_channels_count,
                close_friends_count,
                updated_at_ms
        ) VALUES (
            NEW.login,
            0,
            0,
            0,
            0,
            CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
        )
            ON CONFLICT (login) DO UPDATE SET
                following_users_count = GREATEST(0, user_stats_state.following_users_count - 1),
                updated_at_ms = EXCLUDED.updated_at_ms;
        ELSE
            SELECT cn.channel_type_code
            INTO target_channel_type
            FROM channel_names_state cn
            WHERE cn.owner_bch_name = NEW.to_bch_name
              AND cn.channel_root_block_number = NEW.to_block_number
              AND cn.channel_root_block_hash = NEW.to_block_hash
            LIMIT 1;

            IF target_channel_type = 1 THEN
                INSERT INTO user_stats_state (
                    login,
                    owned_public_channels_count,
                    following_users_count,
                    following_channels_count,
                    close_friends_count,
                    updated_at_ms
                ) VALUES (
                    NEW.login,
                    0,
                    0,
                    0,
                    0,
                    CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                )
                ON CONFLICT (login) DO UPDATE SET
                    following_channels_count = GREATEST(0, user_stats_state.following_channels_count - 1),
                    updated_at_ms = EXCLUDED.updated_at_ms;

                INSERT INTO channel_stats_state (
                    owner_bch_name,
                    channel_root_block_number,
                    channel_root_block_hash,
                    owner_login,
                    channel_type_code,
                    subscribers_count,
                    updated_at_ms
                ) VALUES (
                    NEW.to_bch_name,
                    NEW.to_block_number,
                    NEW.to_block_hash,
                    resolved_login,
                    target_channel_type,
                    0,
                    CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                )
                ON CONFLICT (owner_bch_name, channel_root_block_number, channel_root_block_hash) DO UPDATE SET
                    owner_login = EXCLUDED.owner_login,
                    channel_type_code = EXCLUDED.channel_type_code,
                    subscribers_count = GREATEST(0, channel_stats_state.subscribers_count - 1),
                    updated_at_ms = EXCLUDED.updated_at_ms;
            ELSIF target_channel_type IS NULL THEN
                INSERT INTO user_stats_state (
                    login,
                    owned_public_channels_count,
                    following_users_count,
                    following_channels_count,
                    close_friends_count,
                    updated_at_ms
                ) VALUES (
                    NEW.login,
                    0,
                    0,
                    0,
                    0,
                    CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT)
                )
                ON CONFLICT (login) DO UPDATE SET
                    following_channels_count = GREATEST(0, user_stats_state.following_channels_count - 1),
                    updated_at_ms = EXCLUDED.updated_at_ms;
            END IF;
        END IF;
    END IF;

    DELETE FROM connections_state
    WHERE login = NEW.login
      AND rel_type = positive_rel_type
      AND to_login = resolved_login
      AND to_bch_name = NEW.to_bch_name
      AND to_block_number = COALESCE(NEW.to_block_number, 0)
      AND to_block_hash = COALESCE(NEW.to_block_hash, decode(repeat('00', 32), 'hex'));

    RETURN NEW;
END;
$$;

INSERT INTO db_schema_version (id, schema_version, updated_at_ms)
VALUES (1, 17, CAST(EXTRACT(EPOCH FROM clock_timestamp()) * 1000 AS BIGINT))
ON CONFLICT (id) DO UPDATE SET
    schema_version = EXCLUDED.schema_version,
    updated_at_ms = EXCLUDED.updated_at_ms;

COMMIT;
