package blockchain;

import blockchain.body.*;

/** Смысловой парсер новой эпохи. Не выполняет проверки существования целей и состояния БД. */
public final class ContentBodyParser {
    private ContentBodyParser() {}
    public static boolean isChannelText(int subType) {
        return switch (subType) {
            case MsgSubType.TEXT_POST, MsgSubType.TEXT_EDIT_POST, MsgSubType.TEXT_REPOST,
                 MsgSubType.TEXT_CHANNEL_META, MsgSubType.TEXT_CHANNEL_DELETE, MsgSubType.TEXT_ENTRYPOINT,
                 MsgSubType.TEXT_EXERCISE, MsgSubType.TEXT_SERVICE, MsgSubType.TEXT_COURSE -> true;
            default -> false;
        };
    }
    /** Проверяет соответствие линии, затем разбирает CONTENT без legacy-префикса. */
    public static BodyRecord parseForCore(CoreRecord core, ContentRecord content) {
        if (!java.util.Arrays.equals(core.contentHash32(), content.contentHash32()))
            throw new IllegalArgumentException("CONTENT hash не совпадает с CORE");
        boolean header = content.type() == 0 && content.subType() == MsgSubType.HEADER_COMPAT;
        if (content.version() != 1 && !(header && content.version() == HeaderBody.LEGACY_VER))
            throw new IllegalArgumentException("Неподдерживаемая версия CONTENT body");
        if (header != (core.blockNumber() == 0)) throw new IllegalArgumentException("HEADER только в CORE №0");
        CoreRecord.Line line = core.line();
        int expected = switch (content.type()) {
            case 0 -> header ? -1 : CoreRecord.TECH;
            case 1 -> isChannelText(content.subType()) ? -2 : -1;
            case 3 -> CoreRecord.CONNECTION;
            case 4 -> CoreRecord.PROFILE;
            default -> -1;
        };
        boolean match = expected == -1 ? line == null : line != null &&
                (expected == -2 ? LineIndex.isChannel(line.lineCode()) : line.lineCode() == expected);
        if (!match) throw new IllegalArgumentException("CONTENT не соответствует линии CORE");
        short s = (short) content.subType(), v = (short) content.version();
        byte[] bytes = content.bodyBytes();
        BodyRecord body = switch (content.type()) {
            case 0 -> switch (s) {
                case MsgSubType.HEADER_COMPAT -> new HeaderBody(s, v, bytes);
                case MsgSubType.TECH_CREATE_CHANNEL -> new CreateChannelBody(s, v, bytes, line);
                case MsgSubType.TECH_FORK -> new ForkBody(s, v, bytes, line);
                default -> throw new IllegalArgumentException("Неизвестный TECH subtype");
            };
            case 1 -> {
                if (isChannelText(content.subType())) yield new TextLineBody(s, v, bytes, line);
                yield switch (s) {
                    case MsgSubType.TEXT_REPLY, MsgSubType.TEXT_EDIT_REPLY -> new TextReplyBody(s, v, bytes);
                    case MsgSubType.TEXT_RATING -> new TextRatingBody(s, v, bytes);
                    default -> throw new IllegalArgumentException("Неизвестный TEXT subtype");
                };
            }
            case 2 -> new ReactionBody(s, v, bytes);
            case 3 -> new ConnectionBody(s, v, bytes, line);
            case 4 -> new UserParamBody(s, v, bytes, line);
            case 5 -> new StatusActionBody(s, v, bytes);
            default -> throw new IllegalArgumentException("Неизвестный CONTENT type");
        };
        return body.check();
    }
    /** Для нового события, в дополнение к проверкам БД и авторизации вызывающим кодом. */
    public static BodyRecord parseForCreate(CoreRecord core, ContentRecord content) {
        BodyRecord body = parseForCore(core, content);
        if (body instanceof CreateChannelBody create) create.checkForCreate();
        return body;
    }
}
