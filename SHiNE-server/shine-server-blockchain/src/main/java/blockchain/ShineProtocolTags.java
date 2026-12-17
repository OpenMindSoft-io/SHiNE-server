package blockchain;

/**
 * Канонические ANS-104 tag names/value текущего SHiNE transport namespace на сервере.
 *
 * Namespace runtime определяется единственным серверным режимом.
 */
public final class ShineProtocolTags {
    public static final String PROTOCOL = utils.config.ServerEnvironment.PROTOCOL_NAMESPACE;
    public static final String CORE_PROTOCOL = PROTOCOL + "-C", DATA_PROTOCOL = PROTOCOL + "-D";
    private ShineProtocolTags() {}

    public static final String CORE_NAMESPACE = PROTOCOL;
    /** Точный список тегов отдельного сертификата регистрации, в порядке ANS-104. */
    public static final String REGISTRATION_LOGIN_TAG_NAME = "Login";
    public static java.util.List<Ans104DataItem.Tag> registrationTags(String fullLogin) {
        return java.util.List.of(
                new Ans104DataItem.Tag("App", CORE_NAMESPACE),
                new Ans104DataItem.Tag("t", "reg"),
                new Ans104DataItem.Tag(REGISTRATION_LOGIN_TAG_NAME, fullLogin.toLowerCase(java.util.Locale.ROOT)));
    }
    public static final String CORE_NUMBER_TAG_NAME = "n";
    public static final String CORE_LINE_TAG_NAME = "l";
    public static final String NAMESPACE = CORE_NAMESPACE;
    public static final String APP_TAG_NAME = "App";
    public static final String APP_TAG_VALUE = NAMESPACE;
    public static final String CHANNEL_TAG_NAME = "c";
    public static final String TYPE_TAG_NAME = "t";
}
