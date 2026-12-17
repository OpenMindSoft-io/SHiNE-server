package utils.config;

/**
 * ShineSignatureConstants — строковые префиксы/домены, входящие в подписываемые сообщения.
 *
 * ВАЖНО:
 *  - префикс добавляется в начало "чтобы подпись нельзя было переиспользовать" между разными типами сообщений.
 *  - менять значения после релиза нельзя, иначе старые подписи перестанут проверяться.
 */
public final class ShineSignatureConstants {

    private ShineSignatureConstants() {}

    /** Подписываемые данные параметра пользователя: prefix + login + param + time_ms + value */
    public static final String USER_PARAMETER_PREFIX = "SHiNe/UserParameter:";

    /** Подписываемые данные пользовательских настроек: prefix + login + type + key + time_ms + value_text + value_num */
    public static final String USER_SETTINGS_PREFIX = "SHiNe/UserSettings:";

    /** Подписанный watermark чтения канала: prefix + login + owner_bch_name + channel_name + time_ms + read_count */
    public static final String CHANNEL_READ_STATE_PREFIX = "SHiNe/ChannelReadState:";

    /** TAG в HeaderBody (genesis). ASCII "SHiNE". */
    public static final String BLOCKCHAIN_HEADER_TAG = "SHiNE";

    /** DOMAIN для preimage при расчёте hash32 блока. ASCII "SHiNe". */
    public static final String BLOCK_HASH_DOMAIN = "SHiNe";


    // ===================== Фиксированные размеры =====================

    /** Длина SHA-256 хэша, который хранится в блоке. */
    public static final int HASH32_LEN = 32;

    /** Длина подписи Ed25519, которая хранится в блоке. */
    public static final int SIGNATURE64_LEN = 64;

    /** Длина публичного ключа Ed25519. */
    public static final int ED25519_PUBLIC_KEY32_LEN = 32;
}
