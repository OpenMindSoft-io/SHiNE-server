package shine.db.sql;

public final class CurrentUsersSql {

    private CurrentUsersSql() {}

    public static String usersSubquery(String alias) {
        if (alias == null || alias.isBlank()) {
            throw new IllegalArgumentException("alias is blank");
        }
        return """
            (
                SELECT
                    current_users.login AS login,
                    current_users.normalized_login AS normalized_login,
                    current_users.blockchain_name AS blockchain_name,
                    current_users.client_key AS solana_key,
                    current_users.blockchain_key AS blockchain_key,
                    current_users.client_key AS client_key,
                    current_users.is_server AS is_server
                FROM user_identity_current current_users
            ) %s
            """.formatted(alias);
    }
}
