package sync.config;

import java.time.Duration;

public record AppConfig(
        String rpcUrl,
        String websocketUrl,
        String programId,
        String databaseUrl,
        String databaseUser,
        String databasePassword,
        Duration pollInterval,
        String commitment
) {

    public static final String DEFAULT_PROGRAM_ID =
            "SHiNEPr1APdAgNBteUyBXcNovaHctpSjUu8oH2ZJdN6";

    public static final String FIXED_COMMITMENT =
            "confirmed";

    public static final String ENABLED_KEY =
            "solana.users.sync.enabled";
    public static final String RPC_URL_KEY =
            "solana.users.sync.rpcUrl";
    public static final String WEBSOCKET_URL_KEY =
            "solana.users.sync.wsUrl";
    public static final String PROGRAM_ID_KEY =
            "solana.users.sync.programId";
    public static final String DATABASE_URL_KEY =
            "solana.users.sync.databaseUrl";
    public static final String DATABASE_USER_KEY =
            "solana.users.sync.dbUser";
    public static final String DATABASE_PASSWORD_KEY =
            "solana.users.sync.dbPassword";
    public static final String POLL_INTERVAL_KEY =
            "solana.users.sync.pollIntervalSeconds";
    public static final String LEGACY_SOLANA_RPC_URL_KEY =
            "solana.rpcUrl";

    public static boolean isEnabled(
            utils.config.AppConfig serverConfig
    ) {
        String value =
                trimToNull(
                        serverConfig.getParam(ENABLED_KEY)
                );

        if (value == null) {
            return false;
        }

        return Boolean.parseBoolean(value);
    }

    public static AppConfig fromServerConfig(
            utils.config.AppConfig serverConfig
    ) {

        String rpcUrl = optionalParam(serverConfig, RPC_URL_KEY);
        if (rpcUrl == null) rpcUrl = utils.config.SolanaProgramsConfig.SOLANA_RPC_URL;

        String websocketUrl =
                requireParam(
                        serverConfig,
                        WEBSOCKET_URL_KEY
                );

        String programId =
                optionalParam(
                        serverConfig,
                        PROGRAM_ID_KEY
                );

        if (programId == null) {
            programId =
                    DEFAULT_PROGRAM_ID;
        }

        String databaseUrl =
                requireParam(
                        serverConfig,
                        DATABASE_URL_KEY
                );

        String databaseUser =
                requireParam(
                        serverConfig,
                        DATABASE_USER_KEY
                );

        String databasePassword =
                requireParam(
                        serverConfig,
                        DATABASE_PASSWORD_KEY
                );

        long pollIntervalSeconds =
                parsePositiveLong(
                        optionalParam(
                                serverConfig,
                                POLL_INTERVAL_KEY
                        ),
                        300L,
                        POLL_INTERVAL_KEY
                );

        return new AppConfig(
                rpcUrl,
                websocketUrl,
                programId,
                databaseUrl,
                databaseUser,
                databasePassword,
                Duration.ofSeconds(
                        pollIntervalSeconds
                ),
                FIXED_COMMITMENT
        );
    }

    private static long parsePositiveLong(
            String rawValue,
            long defaultValue,
            String envName
    ) {

        if (rawValue == null) {
            return defaultValue;
        }

        try {

            long value =
                    Long.parseLong(
                            rawValue
                    );

            if (value <= 0L) {
                throw new IllegalArgumentException(
                        envName + " must be > 0"
                );
            }

            return value;

        } catch (NumberFormatException exception) {

            throw new IllegalArgumentException(
                    envName + " must be a positive integer",
                    exception
            );
        }
    }

    private static String firstRequired(
            utils.config.AppConfig serverConfig,
            String humanName,
            String... names
    ) {

        for (String name : names) {
            String value =
                    optionalParam(
                            serverConfig,
                            name
                    );

            if (value != null) {
                return value;
            }
        }

        throw new IllegalStateException(
                "Missing required server config: "
                        + humanName
        );
    }

    private static String requireParam(
            utils.config.AppConfig serverConfig,
            String name
    ) {

        String value =
                optionalParam(
                        serverConfig,
                        name
                );

        if (value == null) {
            throw new IllegalStateException(
                    "Missing required server config: "
                            + name
            );
        }

        return value;
    }

    private static String optionalParam(
            utils.config.AppConfig serverConfig,
            String name
    ) {

        String value =
                serverConfig.getParam(name);

        return trimToNull(value);
    }

    private static String trimToNull(
            String value
    ) {

        if (value == null) {
            return null;
        }

        String trimmed =
                value.trim();

        if (trimmed.isEmpty()) {
            return null;
        }

        return trimmed;
    }
}
