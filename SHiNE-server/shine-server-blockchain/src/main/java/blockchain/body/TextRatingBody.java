package blockchain.body;

import blockchain.MsgSubType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/** TEXT_RATING. External target = login + forkNumber + blockNumber + hash32. */
public final class TextRatingBody implements BodyRecord, BodyHasTarget {
    public static final short TYPE = 1;
    public static final short VER = 1;
    public static final int KEY = ((TYPE & 0xFFFF) << 16) | (VER & 0xFFFF);

    public final short subType;
    public final short version;
    public final String toLogin;
    public final int toForkNumber;
    public final int toBlockGlobalNumber;
    public final byte[] toBlockHash32;
    public final String message;

    public TextRatingBody(short subType, short version, byte[] bodyBytes) {
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;
        if ((version & 0xFFFF) != (VER & 0xFFFF)) throw new IllegalArgumentException("TextRatingBody version must be 1");
        if ((subType & 0xFFFF) != (MsgSubType.TEXT_RATING & 0xFFFF)) throw new IllegalArgumentException("TextRatingBody supports only TEXT_RATING");
        ByteBuffer bb = ByteBuffer.wrap(bodyBytes).order(ByteOrder.BIG_ENDIAN);
        BodyTargetSupport.ExternalTarget t = BodyTargetSupport.readExternal(bb, "RATING", 2);
        this.toLogin = t.login();
        this.toForkNumber = t.forkNumber();
        this.toBlockGlobalNumber = t.blockNumber();
        this.toBlockHash32 = t.blockHash32();
        this.message = readText(bb);
        if (bb.hasRemaining()) throw new IllegalArgumentException("Unexpected RATING tail");
    }

    public TextRatingBody(String toLogin, int toForkNumber, int toBlockGlobalNumber, byte[] toBlockHash32, String message) {
        Objects.requireNonNull(message, "message == null");
        if (message.isBlank()) throw new IllegalArgumentException("message is blank");
        BodyTargetSupport.validateExternal(toLogin, toForkNumber, toBlockGlobalNumber, toBlockHash32, "RATING");
        this.subType = MsgSubType.TEXT_RATING;
        this.version = VER;
        this.toLogin = toLogin;
        this.toForkNumber = toForkNumber;
        this.toBlockGlobalNumber = toBlockGlobalNumber;
        this.toBlockHash32 = Arrays.copyOf(toBlockHash32, 32);
        this.message = message;
    }

    @Override public TextRatingBody check() {
        if ((subType & 0xFFFF) != (MsgSubType.TEXT_RATING & 0xFFFF)) throw new IllegalArgumentException("Bad RATING subType");
        BodyTargetSupport.validateExternal(toLogin, toForkNumber, toBlockGlobalNumber, toBlockHash32, "RATING");
        if (message == null || message.isBlank()) throw new IllegalArgumentException("message is blank");
        if (message.getBytes(StandardCharsets.UTF_8).length > 65535) throw new IllegalArgumentException("Text too long");
        return this;
    }

    @Override public byte[] toBytes() {
        check();
        byte[] text = message.getBytes(StandardCharsets.UTF_8);
        ByteBuffer bb = ByteBuffer.allocate(BodyTargetSupport.externalSize(toLogin) + 2 + text.length).order(ByteOrder.BIG_ENDIAN);
        BodyTargetSupport.writeExternal(bb, toLogin, toForkNumber, toBlockGlobalNumber, toBlockHash32, "RATING");
        bb.putShort((short) text.length).put(text);
        return bb.array();
    }

    @Override public String toLogin() { return toLogin; }
    @Override public Integer toForkNumber() { return toForkNumber; }
    @Override public Integer toBlockGlobalNumber() { return toBlockGlobalNumber; }
    @Override public byte[] toBlockHashBytes() { return Arrays.copyOf(toBlockHash32, 32); }

    private static String readText(ByteBuffer bb) {
        if (bb.remaining() < 2) throw new IllegalArgumentException("RATING text length missing");
        int len = Short.toUnsignedInt(bb.getShort());
        if (len <= 0 || bb.remaining() < len) throw new IllegalArgumentException("RATING text invalid");
        byte[] bytes = new byte[len]; bb.get(bytes);
        var dec = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        try { String s = dec.decode(ByteBuffer.wrap(bytes)).toString(); if (s.isBlank()) throw new IllegalArgumentException("RATING text blank"); return s; }
        catch (CharacterCodingException e) { throw new IllegalArgumentException("RATING text invalid UTF-8", e); }
    }
}
