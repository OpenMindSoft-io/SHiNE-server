package blockchain;

/** Канонические линии CORE v2; Frame v1 использует старую модель. */
public final class LineIndex {
    private LineIndex() {}
    public static final int DEFAULT_CHANNEL = 0;
    public static final int USER_PROFILE = CoreRecord.PROFILE;
    public static final int CONNECTION = CoreRecord.CONNECTION;
    public static final int TECH = CoreRecord.TECH;
    public static final int MAX_CHANNEL = CoreRecord.MAX_BLOCK_NUMBER;
    public static boolean isChannel(int code) { return code >= 0 && code <= MAX_CHANNEL; }
}
