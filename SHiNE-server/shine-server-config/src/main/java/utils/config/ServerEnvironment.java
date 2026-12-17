package utils.config;

/** Единый неизменяемый режим процесса. Только точное false включает production. */
public final class ServerEnvironment {
    private ServerEnvironment() {}
    public static final String PRODUCTION_PROTOCOL_NAMESPACE = "SHiNE";
    public static boolean isTestMode(String value) { return !"false".equals(value); }
    private static String configuredMode() {
        // Чистые protocol-тесты не требуют серверного application.properties.
        if (!java.nio.file.Files.exists(java.nio.file.Path.of("application.properties"))
                && ServerEnvironment.class.getClassLoader().getResource("application.properties") == null) return null;
        return AppConfig.getInstance().getFileParam("server.testMode");
    }
    public static final boolean TEST_MODE = isTestMode(configuredMode());
    public static final String PROTOCOL_NAMESPACE = configuredProtocolNamespace();
    private static String configuredProtocolNamespace() {
        if (!TEST_MODE) return PRODUCTION_PROTOCOL_NAMESPACE;
        if (!java.nio.file.Files.isRegularFile(java.nio.file.Path.of("application.properties"))
                && ServerEnvironment.class.getClassLoader().getResource("application.properties") == null) return "test5511";
        String configured = AppConfig.getInstance().getFileParam("blockchain.protocolNamespace");
        String value = configured == null || configured.isBlank() ? "test5511" : configured.trim();
        if (!value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))
            throw new IllegalStateException("Invalid blockchain.protocolNamespace");
        return value;
    }
    public static final String SOLANA_CLUSTER = TEST_MODE ? "devnet" : "mainnet-beta";
    public static final String DEFAULT_RPC_URL = "https://api." + SOLANA_CLUSTER + ".solana.com";
}
