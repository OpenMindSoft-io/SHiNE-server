package utils.config;

/**
 * Публичные адреса Solana-программ SHiNE.
 * Program ID одинаковые для mainnet/devnet; кластер определяется ServerEnvironment.
 * RPC можно переопределять в application.properties.
 */
public final class SolanaProgramsConfig {

    private SolanaProgramsConfig() {}

    private static final AppConfig CONFIG = AppConfig.getInstance();

    public static final String SOLANA_CLUSTER = ServerEnvironment.SOLANA_CLUSTER;
    public static final String SOLANA_RPC_URL = getParam("solana.rpcUrl", ServerEnvironment.DEFAULT_RPC_URL);

    // Программа регистрации пользователей (shine_users), задеплоена в mainnet.
    public static final String SHINE_USERS_PROGRAM_ID = "SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6";

    // Отдельно фиксируем адреса связанной инфраструктуры, чтобы UI/сервер ссылались одинаково.
    public static final String SHINE_LOGIN_GUARD_PROGRAM_ID = "SHiGxGsXGioQYCYhchQ5R7KWoxN5UjFAFsucPf6sfnh";
    public static final String SHINE_PAYMENTS_PROGRAM_ID = "SHiPmXbM9Fs9khzRUW3TGKsS2W84aqaXTxs3ZkajW9v";

    private static String getParam(String key, String defaultValue) {
        String value = CONFIG.getParam(key);
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        return value.trim();
    }
}
