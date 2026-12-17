package blockchain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import utils.crypto.Ed25519Util;

/** Core/Data test5511. Три подписи проверяются одним ключом. */
public final class CoreContentTransport {
    private CoreContentTransport() {}
    public static List<Ans104DataItem.Tag> coreTags(CoreRecord core) {
        var tags = new ArrayList<Ans104DataItem.Tag>();
        tags.add(new Ans104DataItem.Tag("Protocol", ShineProtocolTags.CORE_PROTOCOL));
        tags.add(new Ans104DataItem.Tag(ShineProtocolTags.CORE_NUMBER_TAG_NAME, Integer.toString(core.blockNumber())));
        if (core.line() != null) tags.add(new Ans104DataItem.Tag(ShineProtocolTags.CORE_LINE_TAG_NAME, lineTag(core.line().lineCode())));
        return List.copyOf(tags);
    }
    public static String lineTag(int code) {
        return switch (code) {
            case CoreRecord.PROFILE -> "P";
            case CoreRecord.CONNECTION -> "C";
            case CoreRecord.TECH -> "T";
            default -> {
                if (code < 0 || code > CoreRecord.MAX_BLOCK_NUMBER) throw new IllegalArgumentException("Неизвестный системный тег линии");
                yield Integer.toString(code);
            }
        };
    }
    private static void require(boolean ok, String message) { if (!ok) throw new IllegalArgumentException(message); }
    private static void verify(Ans104DataItem item, byte[] expectedOwner, byte[] expectedId) {
        require(item.ownerEquals(ProtocolHash.copy32(expectedOwner)), "Неавторизованный owner");
        require(Arrays.equals(item.id32(), ProtocolHash.copy32(expectedId)), "DataItem ID не совпадает");
        require(item.verifySignature(), "Неверная подпись ANS-104");
    }
    public static final class WrongAppNamespace extends IllegalArgumentException {
        public WrongAppNamespace() { super("WRONG_APP_NAMESPACE"); }
    }
    public static void requireApp(Ans104DataItem item) {
        if (!item.tags().stream().filter(t -> t.name().equals("Protocol")).toList().equals(
                List.of(new Ans104DataItem.Tag("Protocol", ShineProtocolTags.CORE_PROTOCOL))))
            throw new WrongAppNamespace();
    }
    public static CoreRecord verifyCore(Ans104DataItem item, byte[] authorizedOwner, byte[] expectedId, long nowSeconds) {
        requireApp(item);
        verify(item, authorizedOwner, expectedId);
        CoreRecord core = CoreRecord.parse(item.data()); core.checkTimestamp(nowSeconds);
        require(Ed25519Util.verify(core.coreHash32(), core.signature64(), authorizedOwner), "Invalid internal signature");
        checkTags(item, coreTags(core));
        return core;
    }
    /** Только соответствие payload подписанному CORE; это не проверка собственной подписи CONTENT. */
    public static ContentRecord verifyPayload(CoreRecord core, byte[] payload) {
        require(payload != null && payload.length <= ContentRecord.MAX_PAYLOAD_SIZE, "Неверная длина CONTENT");
        byte[] snapshot = payload.clone();
        ContentRecord data = ContentRecord.parse(snapshot);
        require(Arrays.equals(core.contentHash32(), data.contentHash32()), "Data hash mismatch");
        require(Arrays.equals(core.coreHash32(), Arrays.copyOfRange(snapshot, snapshot.length-32, snapshot.length)), "Data backlink mismatch");
        return data;
    }
    private static void checkTags(Ans104DataItem item, List<Ans104DataItem.Tag> expected) {
        var seen = new java.util.HashSet<String>();
        for (var tag : item.tags()) require(seen.add(tag.name()), "Duplicate tag");
        for (var tag : expected) require(item.tags().contains(tag), "Missing or inconsistent " + tag.name());
    }
    public static List<Ans104DataItem.Tag> dataTags(int n, ContentRecord data) {
        var tags = new ArrayList<Ans104DataItem.Tag>();
        tags.add(new Ans104DataItem.Tag("Protocol", ShineProtocolTags.DATA_PROTOCOL));
        tags.add(new Ans104DataItem.Tag("n", Integer.toString(n)));
        byte[] body = data.bodyBytes();
        if (data.type()==0 && data.subType()==0) {
            require(n==0 && body.length>5 && body.length>=6+Byte.toUnsignedInt(body[5]), "Invalid HEADER");
            String login = new String(body,6,Byte.toUnsignedInt(body[5]),java.nio.charset.StandardCharsets.UTF_8);
            tags.add(new Ans104DataItem.Tag("user", login.toLowerCase(java.util.Locale.ROOT)));
        } else if (data.type()==1 && (data.subType()==20 || data.subType()==21)) {
            boolean reply = data.subType()==20;
            require(body.length>0, "Empty reply");
            int offset = reply ? 7+Byte.toUnsignedInt(body[0]) : 4;
            require(body.length>=offset+32, "Truncated target");
            tags.add(new Ans104DataItem.Tag("k", reply ? "reply" : "replyedit"));
            tags.add(new Ans104DataItem.Tag("to",java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(Arrays.copyOfRange(body,offset,offset+32))));
        }
        return tags;
    }
    /** authorizedOwner должен быть owner уже проверенного CORE, а не произвольный ключ CONTENT. */
    public static ContentRecord verifyContent(CoreRecord core, Ans104DataItem item, byte[] authorizedOwner) {
        verify(item, authorizedOwner, core.contentDataItemId32());
        ContentRecord data = verifyPayload(core, item.data());
        checkTags(item, dataTags(core.blockNumber(), data));
        return data;
    }
    public record VerifiedPair(CoreRecord core, ContentRecord content) {}
    /** Криптографическая проверка пары; семантика проверяется ContentBodyParser отдельно. */
    public static VerifiedPair verifyPair(Ans104DataItem coreItem, byte[] expectedCoreId, Ans104DataItem contentItem,
                                          byte[] authorizedOwner, long nowSeconds) {
        CoreRecord core = verifyCore(coreItem, authorizedOwner, expectedCoreId, nowSeconds);
        return new VerifiedPair(core, verifyContent(core, contentItem, coreItem.owner32()));
    }
    /** Test writers only. Both predecessor IDs come from previously signed items. */
    public static CoreContentContainer.Parts createPair(byte[] prevHash, int n, long time, ContentRecord data,
            CoreRecord.Line line, byte[] prevId, byte[] lineId, byte[] seed) {
        byte[] digest=data.contentHash32();
        // The temporary nonzero address is outside the hash prefix and never serialized on the wire.
        byte[] hash=new CoreRecord(prevHash,n,time,digest,digest,line,new byte[64],prevId,lineId).coreHash32();
        byte[] prefix=data.toBytes();
        byte[] payload=java.nio.ByteBuffer.allocate(prefix.length+32).put(prefix).put(hash).array();
        var content=sign(payload,dataTags(n,data),seed);
        var core=new CoreRecord(prevHash,n,time,digest,content.id32(),line,Ed25519Util.sign(hash,seed),prevId,lineId);
        return new CoreContentContainer.Parts(sign(core.toBytes(),coreTags(core),seed),content);
    }
    /** Для локального тестового издателя; production сервер не получает приватный ключ пользователя. */
    public static Ans104DataItem sign(byte[] payload, List<Ans104DataItem.Tag> tags, byte[] seed) {
        byte[] owner = Ed25519Util.derivePublicKey(seed);
        byte[] sig = Ed25519Util.sign(Ans104DataItem.buildSigningMessage(owner, tags, payload), seed);
        return new Ans104DataItem(Ans104DataItem.serializeEd25519(sig, owner, tags, payload));
    }
}
