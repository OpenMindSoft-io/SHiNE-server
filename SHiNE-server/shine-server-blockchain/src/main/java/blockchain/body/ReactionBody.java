package blockchain.body;

import blockchain.MsgSubType;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Objects;

/** REACTION LIKE/UNLIKE. External target = login + forkNumber + blockNumber + hash32. */
public final class ReactionBody implements BodyRecord, BodyHasTarget {
    public static final short TYPE = 2;
    public static final short VER = 1;
    public static final int KEY = ((TYPE & 0xFFFF) << 16) | (VER & 0xFFFF);

    public final short subType;
    public final short version;
    public final String toLogin;
    public final int toForkNumber;
    public final int toBlockGlobalNumber;
    public final byte[] toBlockHash32;

    public ReactionBody(short subType, short version, byte[] bodyBytes) {
        Objects.requireNonNull(bodyBytes, "bodyBytes == null");
        this.subType = subType;
        this.version = version;
        if ((version & 0xFFFF) != (VER & 0xFFFF)) throw new IllegalArgumentException("ReactionBody version must be 1");
        if (!isSupportedSubType(subType)) throw new IllegalArgumentException("Bad reaction subType: " + (subType & 0xFFFF));
        ByteBuffer bb = ByteBuffer.wrap(bodyBytes).order(ByteOrder.BIG_ENDIAN);
        BodyTargetSupport.ExternalTarget t = BodyTargetSupport.readExternal(bb, "REACTION", 0);
        this.toLogin = t.login();
        this.toForkNumber = t.forkNumber();
        this.toBlockGlobalNumber = t.blockNumber();
        this.toBlockHash32 = t.blockHash32();
        if (bb.hasRemaining()) throw new IllegalArgumentException("Unexpected REACTION tail");
    }

    public ReactionBody(short subType, String toLogin, int toForkNumber, int toBlockGlobalNumber, byte[] toBlockHash32) {
        if (!isSupportedSubType(subType)) throw new IllegalArgumentException("Bad reaction subType");
        BodyTargetSupport.validateExternal(toLogin, toForkNumber, toBlockGlobalNumber, toBlockHash32, "REACTION");
        this.subType = subType;
        this.version = VER;
        this.toLogin = toLogin;
        this.toForkNumber = toForkNumber;
        this.toBlockGlobalNumber = toBlockGlobalNumber;
        this.toBlockHash32 = Arrays.copyOf(toBlockHash32, 32);
    }

    @Override public ReactionBody check() {
        if (!isSupportedSubType(subType)) throw new IllegalArgumentException("Bad reaction subType");
        BodyTargetSupport.validateExternal(toLogin, toForkNumber, toBlockGlobalNumber, toBlockHash32, "REACTION");
        return this;
    }

    @Override public byte[] toBytes() {
        check();
        ByteBuffer bb = ByteBuffer.allocate(BodyTargetSupport.externalSize(toLogin)).order(ByteOrder.BIG_ENDIAN);
        BodyTargetSupport.writeExternal(bb, toLogin, toForkNumber, toBlockGlobalNumber, toBlockHash32, "REACTION");
        return bb.array();
    }

    @Override public String toLogin() { return toLogin; }
    @Override public Integer toForkNumber() { return toForkNumber; }
    @Override public Integer toBlockGlobalNumber() { return toBlockGlobalNumber; }
    @Override public byte[] toBlockHashBytes() { return Arrays.copyOf(toBlockHash32, 32); }

    private static boolean isSupportedSubType(short subType) {
        int st = subType & 0xFFFF;
        return st == (MsgSubType.REACTION_LIKE & 0xFFFF) || st == (MsgSubType.REACTION_UNLIKE & 0xFFFF);
    }
}
