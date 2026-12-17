package sync.codec;

import com.fasterxml.jackson.databind.JsonNode;
import sync.util.Base58Util;
import sync.util.SolanaPdaUtil;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

public final class ShineUsersCodec {

    public static final String MAGIC =
            "SHiNE";

    public static final int IX_INIT_USERS_ECONOMY_CONFIG =
            1;

    public static final int IX_UPDATE_USERS_ECONOMY_CONFIG =
            2;

    public static final int IX_CREATE_USER_PDA =
            3;

    public static final int IX_UPDATE_USER_PDA =
            4;

    public static final int IX_CLOSE_LEGACY_USER_PDA =
            6;

    public static final int IX_CREATE_NAMESPACE = 7;
    public static final int IX_UPDATE_NAMESPACE_PRICE = 8;
    public static final int IX_SUPPORT_USER = 9;
    public static final int IX_SUPPORT_DAO = 10;

    public static final long START_REGISTRATION_FEE_LAMPORTS =
            10_000_000L;

    public static final long START_LAMPORTS_PER_LIMIT_STEP =
            100_000L;

    public static final long START_BONUS_LIMIT =
            100_000L;

    private static final int BLOCK_TYPE_RECOVERY_KEY =
            0;

    private static final int BLOCK_TYPE_ROOT_KEY =
            1;

    private static final int BLOCK_TYPE_CLIENT_KEY =
            2;

    private static final int BLOCK_TYPE_BLOCKCHAIN_REGISTRY =
            3;

    private static final int BLOCK_TYPE_SERVER_PROFILE =
            30;

    private static final int BLOCK_TYPE_ACCESS_SERVERS =
            40;

    private static final int BLOCK_TYPE_SESSIONS =
            50;

    private static final int BLOCK_TYPE_TRUSTED_STATE =
            70;

    private static final int BLOCK_TYPE_ARCHIVE_HEAD =
            100;

    private static final int BLOCK_VERSION_0 =
            0;

    private static final int BLOCKCHAIN_TYPE_MAIN_USER =
            1;

    private static final byte[] ZERO_HASH =
            new byte[32];

    private ShineUsersCodec() {
    }

    public static ParsedInstruction parseShineUsersInstruction(
            JsonNode instructionNode,
            String expectedProgramId
    ) {

        if (instructionNode == null) {
            return null;
        }

        String programId =
                instructionNode.path("programId")
                        .asText("");

        if (!expectedProgramId.equals(programId)) {
            return null;
        }

        String dataBase58 =
                instructionNode.path("data")
                        .asText("");

        if (dataBase58.isBlank()) {
            return new ParsedInstruction(
                    TxKind.OTHER,
                    false,
                    null,
                    null,
                    null,
                    null
            );
        }

        byte[] data =
                Base58Util.decode(
                        dataBase58
                );

        Reader reader =
                new Reader(data);

        int tag =
                reader.readU8();

        List<String> accounts =
                readInstructionAccounts(
                        instructionNode.path("accounts")
                );

        return switch (tag) {
            case IX_INIT_USERS_ECONOMY_CONFIG ->
                    new ParsedInstruction(
                            TxKind.INIT_USERS_ECONOMY_CONFIG,
                            false,
                            null,
                            null,
                            EconomyConfigState.initial(),
                            null
                    );

            case IX_UPDATE_USERS_ECONOMY_CONFIG -> {
                // Historical v1 transactions contain three u64s, v2 only update fee.
                int payloadBytes = reader.remaining();
                EconomyConfigState economy = switch (payloadBytes) {
                    case 8 -> new EconomyConfigState(2, 0L, 0L, 0L, reader.readU64());
                    case 24 -> new EconomyConfigState(1, reader.readU64(), reader.readU64(), reader.readU64(), 20_000L);
                    default -> throw new IllegalArgumentException("Invalid economy config instruction length");
                };
                yield new ParsedInstruction(TxKind.UPDATE_USERS_ECONOMY_CONFIG,
                        false, null, null, economy, null);
            }

            case IX_UPDATE_NAMESPACE_PRICE ->
                    new ParsedInstruction(
                            TxKind.UPDATE_NAMESPACE_PRICE,
                            true,
                            accountAt(accounts, 1),
                            null,
                            null,
                            null
                    );

            case IX_CREATE_NAMESPACE ->
                    new ParsedInstruction(
                            TxKind.CREATE_NAMESPACE,
                            true,
                            accountAt(accounts, 1),
                            null,
                            null,
                            null
                    );

            case IX_CREATE_USER_PDA ->
                    parseV12PdaMutationInstruction(
                            TxKind.CREATE_USER_PDA, reader, accounts
                    );

            case IX_UPDATE_USER_PDA ->
                    parseV12PdaMutationInstruction(
                            TxKind.UPDATE_USER_PDA, reader, accounts
                    );

            case IX_CLOSE_LEGACY_USER_PDA ->
                    new ParsedInstruction(
                            TxKind.CLOSE_LEGACY_USER_PDA,
                            false,
                            null,
                            reader.readStringU8(),
                            null,
                            null
                    );

            // Основной PDA-sync должен знать только логин отправителя.
            // Финансовый индексатор отдельно декодирует Stars, проверяет события
            // и отбрасывает историю старого тестового протокола. Здесь нельзя
            // разбирать старые поля как новый target: иначе sync может упасть
            // на транзакциях до обновления программы в Devnet.
            case IX_SUPPORT_USER -> {
                String senderLogin = reader.readStringU8();
                yield new ParsedInstruction(TxKind.SUPPORT_USER, false, null, senderLogin, null, null);
            }

            case IX_SUPPORT_DAO -> {
                String senderLogin = reader.readStringU8();
                yield new ParsedInstruction(TxKind.SUPPORT_DAO, false, null, senderLogin, null, null);
            }

            default ->
                    new ParsedInstruction(
                            TxKind.OTHER,
                            false,
                            null,
                            null,
                            null,
                            null
                    );
        };
    }

    public static UserPdaSnapshot parseUserPdaAccount(
            String pdaAddress,
            long slot,
            String rawDataBase64,
            String lastTxSignature
    ) {

        byte[] raw =
                Base64.getDecoder()
                        .decode(rawDataBase64);

        if (raw.length < 9) {
            throw new IllegalArgumentException(
                    "PDA record too short"
            );
        }

        String magic =
                new String(
                        raw,
                        0,
                        5,
                        StandardCharsets.UTF_8
                );

        if (!MAGIC.equals(magic)) {
            throw new IllegalArgumentException(
                    "Unsupported PDA magic"
            );
        }

        int formatMajor = raw[5] & 0xFF;
        int formatMinor = raw[6] & 0xFF;
        if (formatMajor == 1 && formatMinor == 0) {
            return parseUserPdaAccountV12(pdaAddress, slot, rawDataBase64, lastTxSignature, raw);
        }
        throw new IllegalArgumentException("Unsupported PDA format " + formatMajor + "." + formatMinor);
    }

    /** Счётчики Stars в сотых долях; версии с lamports не поддерживаются. */
    public static SupportStats parseSupportStats(byte[] raw) {
        if (raw == null || raw.length < 9) throw new IllegalArgumentException("PDA record too short");
        int recordLen = u16le(raw, 7);
        if (recordLen > raw.length) throw new IllegalArgumentException("Invalid record_len");
        if ((raw[recordLen] & 0xFF) != 2) throw new IllegalArgumentException("Unsupported support stats version; required Stars v2");
        if (recordLen + 25 > raw.length) throw new IllegalArgumentException("Truncated support stats");
        return new SupportStats(2, u64le(raw, recordLen + 1), u64le(raw, recordLen + 9), u64le(raw, recordLen + 17));
    }

    private static long u64le(byte[] bytes, int offset) {
        long value = 0L;
        for (int i = 0; i < 8; i++) value |= (long) (bytes[offset + i] & 0xFF) << (8 * i);
        return value;
    }

    private static UserPdaSnapshot parseUserPdaAccountV10(
            String pdaAddress,
            long slot,
            String rawDataBase64,
            String lastTxSignature,
            byte[] raw
    ) {
        int recordLen = u16le(raw, 7);
        if (recordLen < 9 + 64 || recordLen > raw.length) {
            throw new IllegalArgumentException("Invalid PDA 1.0 record length");
        }

        byte[] useful = new byte[recordLen];
        System.arraycopy(raw, 0, useful, 0, recordLen);
        Reader reader = new Reader(useful);
        reader.skip(9);

        long createdAtMs = reader.readU64();
        long updatedAtMs = reader.readU64();
        int recordNumber = (int) reader.readU32();
        String prevHash = toHex(reader.readFixed(32));
        String login = reader.readStringU8();
        int blocksCount = reader.readU8();

        String recoveryKey = null;
        String rootKey = null;
        String clientKey = null;
        String blockchainName = null;
        String blockchainKey = null;
        long paidLimitBytes = 0L;
        long usedBytes = 0L;
        int lastBlockNumber = 0;
        String lastBlockHash = "";
        String lastBlockSignature = "";
        String arweaveTxId = "";
        String archiveHeadTxId = "";
        String archiveHeadHash = "";
        boolean isServer = false;
        int addressFormatType = 0;
        int addressFormatVersion = 0;
        String serverAddress = "";
        List<String> syncServers = new ArrayList<>();
        List<String> accessServers = new ArrayList<>();
        int sessionsMode = 1;
        List<UserSessionSnapshot> sessions = new ArrayList<>();
        int trustedCount = 0;

        boolean seenRecovery = false;
        boolean seenRoot = false;
        boolean seenClient = false;
        boolean seenBlockchain = false;

        for (int i = 0; i < blocksCount; i++) {
            int blockType = reader.readU8();
            int blockVersion = reader.readU8();
            if (blockVersion != BLOCK_VERSION_0) {
                throw new IllegalArgumentException("Unsupported PDA 1.0 block version: type=" + blockType + " version=" + blockVersion);
            }

            switch (blockType) {
                case BLOCK_TYPE_RECOVERY_KEY -> {
                    if (seenRecovery) throw new IllegalArgumentException("Duplicate RecoveryKeyBlock in PDA 1.0");
                    recoveryKey = Base58Util.encode(reader.readFixed(32));
                    seenRecovery = true;
                }
                case BLOCK_TYPE_ROOT_KEY -> {
                    if (seenRoot) throw new IllegalArgumentException("Duplicate RootKeyBlock in PDA 1.0");
                    rootKey = Base58Util.encode(reader.readFixed(32));
                    seenRoot = true;
                }
                case BLOCK_TYPE_CLIENT_KEY -> {
                    if (seenClient) throw new IllegalArgumentException("Duplicate ClientKeyBlock in PDA 1.0");
                    clientKey = Base58Util.encode(reader.readFixed(32));
                    seenClient = true;
                }
                case BLOCK_TYPE_BLOCKCHAIN_REGISTRY -> {
                    if (seenBlockchain) throw new IllegalArgumentException("Duplicate BlockchainRegistryBlock in PDA 1.0");
                    int count = reader.readU8();
                    if (count < 1) throw new IllegalArgumentException("Empty BlockchainRegistryBlock in PDA 1.0");
                    for (int j = 0; j < count; j++) {
                        int blockchainType = reader.readU8();
                        String currentName = reader.readStringU8();
                        String currentKey = Base58Util.encode(reader.readFixed(32));
                        long currentPaidLimit = reader.readU64();
                        long currentUsedBytes = reader.readU64();
                        long currentLastBlockNumber = reader.readU32();
                        String currentLastBlockHash = toHex(reader.readFixed(32));
                        String currentLastBlockSignature = Base58Util.encode(reader.readFixed(64));
                        int arweavePresent = reader.readU8();
                        String currentArweaveTxId = arweavePresent == 1 ? reader.readStringU8() : "";
                        if (arweavePresent != 0 && arweavePresent != 1) {
                            throw new IllegalArgumentException("Invalid PDA 1.0 arweave_present");
                        }

                        // Runtime SHiNE использует основной пользовательский blockchain (type=1).
                        // Если legacy запись содержит несколько chain records, берём первый MAIN_USER.
                        if (blockchainName == null && blockchainType == BLOCKCHAIN_TYPE_MAIN_USER) {
                            blockchainName = currentName;
                            blockchainKey = currentKey;
                            paidLimitBytes = currentPaidLimit;
                            usedBytes = currentUsedBytes;
                            lastBlockNumber = Math.toIntExact(currentLastBlockNumber);
                            lastBlockHash = currentLastBlockHash;
                            lastBlockSignature = currentLastBlockSignature;
                            arweaveTxId = currentArweaveTxId;
                        }
                    }
                    seenBlockchain = true;
                }
                case BLOCK_TYPE_SERVER_PROFILE -> {
                    int serverFlag = reader.readU8();
                    if (serverFlag != 0 && serverFlag != 1) {
                        throw new IllegalArgumentException("Invalid PDA 1.0 is_server");
                    }
                    isServer = serverFlag == 1;
                    if (isServer) {
                        addressFormatType = reader.readU8();
                        addressFormatVersion = reader.readU8();
                        serverAddress = reader.readStringU8();
                        int count = reader.readU8();
                        for (int j = 0; j < count; j++) syncServers.add(reader.readStringU8());
                    }
                }
                case BLOCK_TYPE_ACCESS_SERVERS -> {
                    int count = reader.readU8();
                    for (int j = 0; j < count; j++) accessServers.add(reader.readStringU8());
                }
                case BLOCK_TYPE_SESSIONS -> {
                    sessionsMode = reader.readU8();
                    int count = reader.readU8();
                    for (int j = 0; j < count; j++) {
                        int sessionType = reader.readU8();
                        int sessionVersion = reader.readU8();
                        String sessionName = reader.readStringU8();
                        String sessionPubKey = Base58Util.encode(reader.readFixed(32));
                        sessions.add(new UserSessionSnapshot(sessionType, sessionVersion, sessionName, sessionPubKey));
                    }
                }
                case BLOCK_TYPE_TRUSTED_STATE -> trustedCount = reader.readU8();
                case BLOCK_TYPE_ARCHIVE_HEAD -> {
                    archiveHeadTxId = Base64.getUrlEncoder().withoutPadding().encodeToString(reader.readFixed(32));
                    archiveHeadHash = toHex(reader.readFixed(32));
                }
                default -> throw new IllegalArgumentException("Unsupported PDA 1.0 block type: " + blockType);
            }
        }

        String signature = Base58Util.encode(reader.readFixed(64));
        if (reader.remaining() != 0) {
            throw new IllegalArgumentException("Unexpected tail inside PDA 1.0 record");
        }
        if (!seenRecovery || !seenRoot || !seenClient || !seenBlockchain
                || recoveryKey == null || rootKey == null || clientKey == null
                || blockchainName == null || blockchainKey == null) {
            throw new IllegalArgumentException("PDA 1.0 misses required blocks");
        }

        return new UserPdaSnapshot(
                pdaAddress, login, recordNumber, slot, lastTxSignature,
                recoveryKey, rootKey, clientKey, blockchainName, blockchainKey, paidLimitBytes,
                usedBytes, lastBlockNumber, lastBlockHash, lastBlockSignature, arweaveTxId,
                archiveHeadTxId, archiveHeadHash,
                isServer, addressFormatType, addressFormatVersion, serverAddress,
                List.copyOf(syncServers), List.copyOf(accessServers), sessionsMode, List.copyOf(sessions), trustedCount,
                createdAtMs, updatedAtMs, prevHash, signature, rawDataBase64,
                List.of(new BlockchainForkSnapshot(0, blockchainKey, createdAtMs, paidLimitBytes))
        );
    }

    private static ParsedInstruction parseV12PdaMutationInstruction(
            TxKind kind,
            Reader reader,
            List<String> accounts
    ) {
        String login = reader.readStringU8();
        return new ParsedInstruction(
                kind,
                true,
                accountAt(accounts, 1),
                login,
                null,
                null
        );
    }

    private static UserPdaSnapshot parseUserPdaAccountV12(
            String pdaAddress,
            long slot,
            String rawDataBase64,
            String lastTxSignature,
            byte[] raw
    ) {
        int recordLen = u16le(raw, 7);
        if (recordLen < 9 + 64 || recordLen > raw.length) {
            throw new IllegalArgumentException("Invalid PDA 1.2 record length");
        }
        byte[] useful = new byte[recordLen];
        System.arraycopy(raw, 0, useful, 0, recordLen);
        Reader reader = new Reader(useful);
        reader.skip(9);
        long createdAtMs = reader.readU64();
        long updatedAtMs = reader.readU64();
        int recordNumber = (int) reader.readU32();
        String prevHash = toHex(reader.readFixed(32));
        String login = reader.readStringU8();
        int blocksCount = reader.readU8();

        String rootKey = null;
        String clientKey = null;
        String blockchainKey = null;
        long paidLimitBytes = 0L;
        int forkCount = 0;
        List<BlockchainForkSnapshot> blockchainForks = new ArrayList<>();
        boolean isServer = false;
        int addressFormatType = 0;
        int addressFormatVersion = 0;
        String serverAddress = "";
        List<String> accessServers = new ArrayList<>();

        for (int i = 0; i < blocksCount; i++) {
            int blockType = reader.readU8();
            int blockVersion = reader.readU8();
            if (blockType == BLOCK_TYPE_ROOT_KEY) {
                if (blockVersion != BLOCK_VERSION_0 || rootKey != null) throw new IllegalArgumentException("Invalid RootKeyBlock");
                rootKey = Base58Util.encode(reader.readFixed(32));
                continue;
            }
            if (blockType == BLOCK_TYPE_CLIENT_KEY) {
                if (blockVersion != BLOCK_VERSION_0 || clientKey != null) throw new IllegalArgumentException("Invalid ClientKeyBlock");
                clientKey = Base58Util.encode(reader.readFixed(32));
                continue;
            }
            int payloadLen = reader.readU16();
            int payloadEnd = reader.cursor + payloadLen;
            if (payloadEnd > recordLen - 64) throw new IllegalArgumentException("Invalid variable block length");
            if (blockVersion == BLOCK_VERSION_0 && blockType == BLOCK_TYPE_BLOCKCHAIN_REGISTRY) {
                int count = reader.readU16();
                if (count < 1) throw new IllegalArgumentException("Empty BlockchainRegistry");
                forkCount = count;
                for (int j = 0; j < count; j++) {
                    blockchainKey = Base58Util.encode(reader.readFixed(32));
                    long forkCreatedAtMs = reader.readU64();
                    paidLimitBytes = reader.readU32();
                    blockchainForks.add(new BlockchainForkSnapshot(
                            j, blockchainKey, forkCreatedAtMs, paidLimitBytes
                    ));
                }
            } else if (blockVersion == BLOCK_VERSION_0 && blockType == BLOCK_TYPE_SERVER_PROFILE) {
                int count = reader.readU8();
                if (count != 1) throw new IllegalArgumentException("PDA 1.2 supports exactly one server address");
                isServer = true;
                for (int j = 0; j < count; j++) {
                    int type = reader.readU8();
                    int version = reader.readU8();
                    String address = reader.readStringU8();
                    if (j == 0) {
                        addressFormatType = type;
                        addressFormatVersion = version;
                        serverAddress = address;
                    }
                }
            } else if (blockVersion == BLOCK_VERSION_0 && blockType == BLOCK_TYPE_ACCESS_SERVERS) {
                int count = reader.readU8();
                if (count > 1) throw new IllegalArgumentException("PDA 1.2 supports at most one access server");
                for (int j = 0; j < count; j++) accessServers.add(reader.readStringU8());
            }
            reader.cursor = payloadEnd;
        }
        String signature = Base58Util.encode(reader.readFixed(64));
        if (rootKey == null || clientKey == null || blockchainKey == null) {
            throw new IllegalArgumentException("PDA 1.2 misses required blocks");
        }
        if (forkCount > 999) throw new IllegalArgumentException("PDA fork limit exceeded: max 999");
        String blockchainName = normalizeLogin(login) + "-" + String.format("%03d", forkCount);
        return new UserPdaSnapshot(
                pdaAddress, login, recordNumber, slot, lastTxSignature,
                "", rootKey, clientKey, blockchainName, blockchainKey, paidLimitBytes,
                0L, 0, "", "", "", "", "",
                isServer, addressFormatType, addressFormatVersion, serverAddress,
                List.of(), List.copyOf(accessServers), 1, List.of(), 0,
                createdAtMs, updatedAtMs, prevHash, signature, rawDataBase64,
                List.copyOf(blockchainForks)
        );
    }

    private static String normalizeLogin(String value) {
        return value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static List<String> readInstructionAccounts(
            JsonNode accountsNode
    ) {

        List<String> accounts =
                new ArrayList<>();

        if (!accountsNode.isArray()) {
            return accounts;
        }

        for (JsonNode node : accountsNode) {
            accounts.add(
                    node.asText("")
            );
        }

        return accounts;
    }

    private static String accountAt(
            List<String> accounts,
            int index
    ) {

        if (index < 0
                || index >= accounts.size()) {
            return null;
        }

        String value =
                accounts.get(index);

        return value == null
                || value.isBlank()
                ? null
                : value;
    }

    private static String toHex(
            byte[] bytes
    ) {
        return HexFormat.of()
                .formatHex(bytes);
    }

    private static byte[] fromHex(
            String hex
    ) {
        if (hex == null
                || hex.isBlank()) {
            return new byte[0];
        }

        return HexFormat.of()
                .parseHex(hex);
    }

    private static int u16le(
            byte[] data,
            int offset
    ) {
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8);
    }

    private static void pushString(
            List<Byte> out,
            String value
    ) {
        pushStringU8(
                out,
                value.getBytes(StandardCharsets.UTF_8)
        );
    }

    private static void pushStringU8(
            List<Byte> out,
            byte[] bytes
    ) {
        out.add((byte) bytes.length);
        pushFixed(
                out,
                bytes
        );
    }

    private static void pushFixed(
            List<Byte> out,
            byte[] bytes
    ) {
        for (byte value : bytes) {
            out.add(value);
        }
    }

    private static void pushU16(
            List<Byte> out,
            int value
    ) {
        out.add((byte) (value & 0xFF));
        out.add((byte) ((value >> 8) & 0xFF));
    }

    private static void pushU32(
            List<Byte> out,
            int value
    ) {
        out.add((byte) (value & 0xFF));
        out.add((byte) ((value >> 8) & 0xFF));
        out.add((byte) ((value >> 16) & 0xFF));
        out.add((byte) ((value >> 24) & 0xFF));
    }

    private static void pushU64(
            List<Byte> out,
            long value
    ) {
        out.add((byte) (value & 0xFF));
        out.add((byte) ((value >> 8) & 0xFF));
        out.add((byte) ((value >> 16) & 0xFF));
        out.add((byte) ((value >> 24) & 0xFF));
        out.add((byte) ((value >> 32) & 0xFF));
        out.add((byte) ((value >> 40) & 0xFF));
        out.add((byte) ((value >> 48) & 0xFF));
        out.add((byte) ((value >> 56) & 0xFF));
    }

    private static final class Reader {

        private final byte[] data;
        private int cursor;

        private Reader(
                byte[] data
        ) {
            this.data = data;
            this.cursor = 0;
        }

        private int readU8() {
            return data[cursor++] & 0xFF;
        }

        private int readU16() {
            int value = (data[cursor] & 0xFF) | ((data[cursor + 1] & 0xFF) << 8);
            cursor += 2;
            return value;
        }

        private long readU32() {
            long value =
                    (data[cursor] & 0xFFL)
                            | ((data[cursor + 1] & 0xFFL) << 8)
                            | ((data[cursor + 2] & 0xFFL) << 16)
                            | ((data[cursor + 3] & 0xFFL) << 24);

            cursor += 4;
            return value;
        }

        private long readU64() {
            long value = 0L;
            for (int i = 0; i < 8; i++) {
                value |= (long) (data[cursor + i] & 0xFF) << (8 * i);
            }
            cursor += 8;
            return value;
        }

        private byte[] readFixed(
                int length
        ) {
            byte[] out =
                    new byte[length];
            System.arraycopy(
                    data,
                    cursor,
                    out,
                    0,
                    length
            );
            cursor += length;
            return out;
        }

        private String readStringU8() {
            int length =
                    readU8();
            String value =
                    new String(
                            data,
                            cursor,
                            length,
                            StandardCharsets.UTF_8
                    );
            cursor += length;
            return value;
        }

        private void skip(
                int bytes
        ) {
            cursor += bytes;
        }

        private int remaining() {
            return data.length - cursor;
        }
    }

    /** Строгий декодер бинарных namespace 1.0/1.1 с проверкой on-chain PDA. */
    public static NamespaceSnapshot parseNamespaceAccount(
            String pdaAddress, long slot, String rawDataBase64,
            String lastTxSignature, String programId
    ) {
        byte[] bytes = Base64.getDecoder().decode(rawDataBase64);
        if (bytes.length < 13 || bytes[0] != 1 || (bytes[1] != 0 && bytes[1] != 1)) {
            throw new IllegalArgumentException("Not a namespace PDA 1.0/1.1");
        }
        int minor = bytes[1] & 0xFF;
        Reader r = new Reader(bytes);
        r.readU8(); r.readU8();
        int type = r.readU8();
        if (type != 1 && type != 2) throw new IllegalArgumentException("Invalid namespace type");
        int minLen = r.readU8();
        String namespace = r.readStringU8();
        if (!namespace.matches("[a-z0-9_]+") || minLen < 1 || namespace.length() + minLen + 1 > 30) {
            throw new IllegalArgumentException("Invalid namespace");
        }
        byte[] feeLittleEndian = r.readFixed(8);
        byte[] feeBigEndian = new byte[9];
        for (int n = 0; n < 8; n++) feeBigEndian[8 - n] = feeLittleEndian[n];
        java.math.BigInteger fee = new java.math.BigInteger(feeBigEndian);
        int currencyCode = minor == 1 ? r.readU8() : 1;
        if (currencyCode != 1) throw new IllegalArgumentException("Unsupported namespace currency code: " + currencyCode);
        String registrarKey = null, serverLogin = null;
        if (type == 2) {
            registrarKey = Base58Util.encode(r.readFixed(32));
            serverLogin = r.readStringU8();
            if (!serverLogin.matches("[A-Za-z0-9_]+@[a-z0-9_]+") || serverLogin.length() > 30) {
                throw new IllegalArgumentException("Invalid access server login");
            }
        }
        if (r.remaining() != 0 || !pdaAddress.equals(SolanaPdaUtil.findNamespacePda(namespace, programId))) {
            throw new IllegalArgumentException("Invalid namespace bytes or PDA address");
        }
        return new NamespaceSnapshot(namespace, pdaAddress, type, minLen,
                fee, currencyCode, registrarKey, serverLogin, slot, lastTxSignature, rawDataBase64);
    }

    public record NamespaceSnapshot(
            String namespace, String pdaAddress, int type, int minLocalpartLength,
            java.math.BigInteger registrationFeeLamports, int currencyCode, String registrarPublicKey,
            String defaultServerLogin, long slot, String lastTxSignature,
            String rawDataBase64
    ) {}

    public enum TxKind {
        INIT_USERS_ECONOMY_CONFIG,
        UPDATE_USERS_ECONOMY_CONFIG,
        CREATE_USER_PDA,
        CREATE_NAMESPACE,
        UPDATE_NAMESPACE_PRICE,
        UPDATE_USER_PDA,
        SUPPORT_USER,
        SUPPORT_DAO,
        CLOSE_LEGACY_USER_PDA,
        OTHER
    }

    public record ParsedInstruction(
            TxKind kind,
            boolean relevant,
            String affectedPdaAddress,
            String affectedLogin,
            EconomyConfigState economyConfigState,
            UserPdaMutation userPdaMutation
    ) {
    }

    public record EconomyConfigState(
            int version,
            long registrationFeeLamports,  // legacy v1 only
            long lamportsPerLimitStep,     // legacy v1 only
            long startBonusLimit,         // legacy v1 only
            long updateFeeLamports        // v2 (v1 fallback 20_000)
    ) {
        public static EconomyConfigState initial() {
            return new EconomyConfigState(2, 0L, 0L, 0L, 20_000L);
        }
    }

    public record SupportStats(int version, long supportSent, long supportReceived, long daoDirect) {}

    public record UserSessionSnapshot(
            int sessionType,
            int sessionVersion,
            String sessionName,
            String sessionPubKey
    ) {
    }

    public record UserPdaMutation() {
    }

    public record BlockchainForkSnapshot(
            int forkIndex,
            String blockchainKey,
            long createdAtMs,
            long paidLimitBytes
    ) {
    }

    public record UserPdaSnapshot(
            String pdaAddress,
            String login,
            int recordNumber,
            long slot,
            String lastTxSignature,
            String recoveryKey,
            String rootKey,
            String clientKey,
            String blockchainName,
            String blockchainKey,
            long paidLimitBytes,
            long usedBytes,
            int lastBlockNumber,
            String lastBlockHash,
            String lastBlockSignature,
            String arweaveTxId,
            String archiveHeadTxId,
            String archiveHeadHash,
            boolean isServer,
            int addressFormatType,
            int addressFormatVersion,
            String serverAddress,
            List<String> syncServers,
            List<String> accessServers,
            int sessionsMode,
            List<UserSessionSnapshot> sessions,
            int trustedCount,
            long createdAtMs,
            long updatedAtMs,
            String prevRecordHash,
            String recordSignature,
            String rawDataBase64,
            List<BlockchainForkSnapshot> blockchainForks
    ) {
        public UserPdaSnapshot withRawDataBase64(
                String value
        ) {
            return new UserPdaSnapshot(
                    pdaAddress,
                    login,
                    recordNumber,
                    slot,
                    lastTxSignature,
                    recoveryKey,
                    rootKey,
                    clientKey,
                    blockchainName,
                    blockchainKey,
                    paidLimitBytes,
                    usedBytes,
                    lastBlockNumber,
                    lastBlockHash,
                    lastBlockSignature,
                    arweaveTxId,
                    archiveHeadTxId,
                    archiveHeadHash,
                    isServer,
                    addressFormatType,
                    addressFormatVersion,
                    serverAddress,
                    syncServers,
                    accessServers,
                    sessionsMode,
                    sessions,
                    trustedCount,
                    createdAtMs,
                    updatedAtMs,
                    prevRecordHash,
                    recordSignature,
                    value,
                    blockchainForks
            );
        }
    }
}
