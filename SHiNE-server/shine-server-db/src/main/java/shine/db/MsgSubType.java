package shine.db;

/**
 * MsgSubType — единое место для ВСЕХ subType сообщений (msg_sub_type).
 *
 * ВАЖНО:
 * - Значения должны совпадать с body-классами (TextLineBody/TextReplyBody/TextRatingBody/ReactionBody/ConnectionBody/UserParamBody/HeaderBody).
 * - После релиза менять числа нельзя (иначе ломается совместимость данных).
 */
public final class MsgSubType {

    private MsgSubType() {}

    /* ===================== HEADER (msg_type=0) ===================== */

    /** HeaderBody: subType всегда 0 (compat). */
    public static final short HEADER_COMPAT = 0;

    /* ===================== TEXT (msg_type=1) ===================== */

    /** POST — обычный пост в канале (в линии канала). */
    public static final short TEXT_POST = 10;

    /** EDIT_POST — редактирование исходного поста. */
    public static final short TEXT_EDIT_POST = 11;

    /** REPLY — ответ на сообщение. */
    public static final short TEXT_REPLY = 20;

    /** EDIT_REPLY — редактирование исходного ответа. */
    public static final short TEXT_EDIT_REPLY = 21;

    /** RATING — target-based отзыв на конкретный блок. */
    public static final short TEXT_RATING = 30;

    /** REPOST — отложенная будущая заготовка репоста сообщения в линии канала. */
    public static final short TEXT_REPOST = 50;

    /** CHANNEL_META — скрытый технический снимок профиля канала. */
    public static final short TEXT_CHANNEL_META = 90;
    public static final short TEXT_CHANNEL_DELETE = 92;

    /** ENTRYPOINT — входная страница канала (line-based). */
    public static final short TEXT_ENTRYPOINT = 100;
    /** EXERCISE — упражнение/комплекс (line-based). */
    public static final short TEXT_EXERCISE = 110;
    /** SERVICE — услуга/процедура (line-based). */
    public static final short TEXT_SERVICE = 120;
    /** COURSE — курс (line-based). */
    public static final short TEXT_COURSE = 130;

    /* ===================== REACTION (msg_type=2) ===================== */

    /** Лайк (LIKE). */
    public static final short REACTION_LIKE = 1;
    /** Снятие лайка (UNLIKE). */
    public static final short REACTION_UNLIKE = 2;

    /* ===================== CONNECTION (msg_type=3) ===================== */
    /**
 * Совпадает с ConnectionBody:
 * SET:   CLOSE_FRIEND=10, FRIEND=14, CONTACT=20, FOLLOW=30, SPOUSE=40, PARENT=50, CHILD=52, SIBLING=54,
 *        KNOWN_PERSON(legacy)=60, SHINE_CONFIRMED=70, SHINE_SEEN=74, OFFICIAL_ACCOUNT_CONFIRMED=80
 * UNSET: UNCLOSE_FRIEND=11, UNFRIEND=15, UNCONTACT=21, UNFOLLOW=31, UNSPOUSE=41, UNPARENT=51, UNCHILD=53, UNSIBLING=55,
 *        UNKNOWN_PERSON(legacy)=61, SHINE_UNCONFIRMED=71, SHINE_UNSEEN=75, OFFICIAL_ACCOUNT_UNCONFIRMED=81
     */

    /** Добавить в близкие друзья (close friend). */
    public static final short CONNECTION_CLOSE_FRIEND = 10;

    /** Удалить из близких друзей (close friend). */
    public static final short CONNECTION_UNCLOSE_FRIEND = 11;

    /** Добавить в друзья. */
    public static final short CONNECTION_FRIEND = 14;

    /** Удалить из друзей. */
    public static final short CONNECTION_UNFRIEND = 15;

    /** Добавить в контакты. */
    public static final short CONNECTION_CONTACT = 20;

    /** Удалить из контактов. */
    public static final short CONNECTION_UNCONTACT = 21;

    // FOLLOW на публичный канал используется. Старый FOLLOW пользователя считается legacy. DO NOT REMOVE.
    /** Подписаться (follow). */
    public static final short CONNECTION_FOLLOW = 30;

    /** Отписаться (unfollow). */
    public static final short CONNECTION_UNFOLLOW = 31;

    // Родственные связи пока не используются в UI. Сохраняем коды. DO NOT REMOVE.
    /** Добавить связь "жена/муж". */
    public static final short CONNECTION_SPOUSE = 40;

    /** Удалить связь "жена/муж". */
    public static final short CONNECTION_UNSPOUSE = 41;

    /** Добавить связь "родитель". */
    public static final short CONNECTION_PARENT = 50;

    /** Удалить связь "родитель". */
    public static final short CONNECTION_UNPARENT = 51;

    /** Добавить связь "ребёнок". */
    public static final short CONNECTION_CHILD = 52;

    /** Удалить связь "ребёнок". */
    public static final short CONNECTION_UNCHILD = 53;

    /** Добавить связь "брат/сестра". */
    public static final short CONNECTION_SIBLING = 54;

    /** Удалить связь "брат/сестра". */
    public static final short CONNECTION_UNSIBLING = 55;

    // Legacy 60/61: принимаем старые данные, но новый UI их не использует. DO NOT REMOVE.
    public static final short CONNECTION_KNOWN_PERSON = 60;
    public static final short CONNECTION_UNKNOWN_PERSON = 61;

    /** Точно уверен, что сияющий. */
    public static final short CONNECTION_SHINE_CONFIRMED = 70;

    /** Не подтверждаю, что сияющий. */
    public static final short CONNECTION_SHINE_UNCONFIRMED = 71;

    // Пока не используется в UI. Сохраняем для совместимости. DO NOT REMOVE.
    /** Мало знаком, но видел сияющим. */
    public static final short CONNECTION_SHINE_SEEN = 74;

    /** Не отмечаю, что видел сияющим. */
    public static final short CONNECTION_SHINE_UNSEEN = 75;

    /** Подтверждение официального аккаунта человека. */
    public static final short CONNECTION_OFFICIAL_ACCOUNT_CONFIRMED = 80;

    /** Снятие подтверждения официального аккаунта человека. */
    public static final short CONNECTION_OFFICIAL_ACCOUNT_UNCONFIRMED = 81;

    /* ===================== USER_PARAM (msg_type=4) ===================== */

    /** Параметр профиля key/value (обе строки). */
    public static final short USER_PARAM_TEXT_TEXT = 1;

    /* ===================== STATUS_ACTION (msg_type=5) ===================== */

    public static final short STATUS_DONE_ONCE = 10;
    public static final short STATUS_LEARNED = 20;
    public static final short STATUS_SERVICE_PASSED = 30;
    public static final short STATUS_CONFIRMED = 100;
    public static final short STATUS_INTERESTED = 110;
    public static final short STATUS_STARTED = 120;
    public static final short STATUS_IN_STUDY = 130;
    public static final short STATUS_ABANDONED = 140;
    public static final short STATUS_COMPLETED = 150;

    /* ===================== РЕЗЕРВ НА БУДУЩЕЕ ===================== */
    // Если позже захочешь BLOCK/UNBLOCK — лучше добавить новые значения,
    // не трогая уже занятые коды.
}
