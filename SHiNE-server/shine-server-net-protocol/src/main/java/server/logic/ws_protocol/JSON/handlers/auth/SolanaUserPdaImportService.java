package server.logic.ws_protocol.JSON.handlers.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import utils.config.SolanaProgramsConfig;
import shine.db.dao.RegistrationIdentityDAO;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Чтение пользовательских и серверных PDA из Solana.
 */
public final class SolanaUserPdaImportService {

    private static final Logger log = LoggerFactory.getLogger(SolanaUserPdaImportService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String MAGIC = "SHiNE";
    private static final int MAX_EFFECTIVE_ACCESS_SERVERS = 1;

    private SolanaUserPdaImportService() {}

    public static SessionTypeCheckResult checkSessionTypeAgainstPda(String loginRaw, String sessionKeyApi, int requestedSessionType) throws Exception {
        String login = normalizeLogin(loginRaw);
        if (login == null) return SessionTypeCheckResult.noRecord();
        // У FREE_CERT нет Solana PDA. Это НЕ означает отсутствие идентичности:
        // AuthChallenge и подпись clientKey уже проверяются через общий индекс.
        RegistrationIdentityDAO.ResolvedIdentity identity = RegistrationIdentityDAO.getInstance().get(login);
        if (identity != null && identity.isFree()) return SessionTypeCheckResult.noRecord();

        ParsedSolanaUser parsed = fetchFromSolana(login);
        if (parsed == null) return SessionTypeCheckResult.noRecord();

        byte[] sessionPubKey32 = AuthSessionTypeSupport.tryParseSessionPublicKey32(sessionKeyApi);
        if (sessionPubKey32 == null) return SessionTypeCheckResult.noRecord();

        for (ParsedSessionRecord session : parsed.sessions()) {
            if (constantTimeEquals(session.sessionPubKey32(), sessionPubKey32)) {
                if (session.sessionType() == requestedSessionType) {
                    return SessionTypeCheckResult.match(session.sessionType(), session.sessionName());
                }
                return SessionTypeCheckResult.mismatch(session.sessionType(), session.sessionName());
            }
        }

        return SessionTypeCheckResult.noRecord();
    }

    /**
     * Чтение server PDA 1.0 по логину сервера. В 1.0 разрешён ровно один endpoint.
     */
    public static ParsedServerProfile fetchServerProfileByLogin(String loginRaw) throws Exception {
        String login = normalizeLogin(loginRaw);
        if (login == null) return null;

        byte[] raw = fetchRawUserPda(login);
        if (raw == null) return null;

        ParsedServerProfile parsed = parseServerProfile(raw);
        if (parsed == null) return null;
        if (!parsed.login.equalsIgnoreCase(login)) return null;
        return parsed;
    }

    public static List<ParsedServerRoute> fetchAccessServerRoutesByLogin(String loginRaw) throws Exception {
        String login = normalizeLogin(loginRaw);
        if (login == null) return List.of();

        ParsedSolanaUser parsed = fetchFromSolana(login);
        if (parsed == null) return List.of();

        Map<String, ParsedServerRoute> routes = new LinkedHashMap<>();
        for (String accessServerLogin : parsed.accessServers()) {
            String normalized = normalizeLogin(accessServerLogin);
            if (normalized == null) continue;

            ParsedServerProfile serverProfile = fetchServerProfileByLogin(normalized);
            if (serverProfile == null || !serverProfile.isServer()) continue;

            String serverAddress = safe(serverProfile.serverAddress());
            if (serverAddress.isBlank()) continue;
            routes.putIfAbsent(normalized, new ParsedServerRoute(normalized, serverAddress));
            if (routes.size() >= MAX_EFFECTIVE_ACCESS_SERVERS) break;
        }
        return new ArrayList<>(routes.values());
    }

    private static ParsedSolanaUser fetchFromSolana(String login) throws Exception {
        byte[] raw = fetchRawUserPda(login);
        if (raw == null) return null;
        ParsedSolanaUser parsed = parseUserPda(raw);
        if (parsed != null && parsed.login.equalsIgnoreCase(login)) {
            return parsed;
        }
        return null;
    }

    private static byte[] fetchRawUserPda(String login) throws Exception {
        // Запись хранит исходный регистр, но адрес PDA зависит только от lowercase.
        String address = sync.util.SolanaPdaUtil.findUserPdaV2(login, SolanaProgramsConfig.SHINE_USERS_PROGRAM_ID);
        String reqJson = MAPPER.writeValueAsString(Map.of(
                "jsonrpc", "2.0", "id", 1,
                "method", "getAccountInfo",
                "params", List.of(address, Map.of("encoding", "base64", "commitment", "confirmed"))));
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(SolanaProgramsConfig.SOLANA_RPC_URL))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(reqJson))
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("Solana RPC HTTP status=" + resp.statusCode());
        }
        JsonNode root = MAPPER.readTree(resp.body());
        if (root.hasNonNull("error")) {
            throw new IllegalStateException("Solana RPC error: " + root.get("error"));
        }
        JsonNode account = root.path("result").path("value");
        if (account.isMissingNode() || account.isNull()) return null;
        if (!SolanaProgramsConfig.SHINE_USERS_PROGRAM_ID.equals(account.path("owner").asText())) {
            throw new IllegalStateException("PDA принадлежит другой программе");
        }
        JsonNode data = account.path("data");
        if (!data.isArray() || data.isEmpty()) return null;
        String b64 = data.get(0).asText("");
        return b64.isBlank() ? null : Base64.getDecoder().decode(b64);
    }

    private static ParsedSolanaUser parseUserPda(byte[] raw) {
        if (raw == null || raw.length < 9) return null;
        if (!MAGIC.equals(new String(raw, 0, 5, StandardCharsets.UTF_8))) return null;
        int major = u8(raw, 5);
        int minor = u8(raw, 6);
        if (major != 1 || minor != 0) return null;
        return parseUserPdaV12(raw);
    }

    private static ParsedSolanaUser parseUserPdaV12(byte[] raw) {
        if (raw == null || raw.length < 128) return null;
        int recordLen = u16le(raw, 7);
        if (recordLen < 73 || recordLen > raw.length) return null;

        int c = 9;
        c += 8;  // created_at_ms
        c += 8;  // updated_at_ms
        c += 4;  // record_number
        c += 32; // prev_record_hash
        if (c >= recordLen) return null;

        int loginLen = u8(raw, c++);
        if (loginLen <= 0 || c + loginLen > recordLen) return null;
        String login = new String(raw, c, loginLen, StandardCharsets.UTF_8);
        c += loginLen;
        if (c >= recordLen) return null;

        int blocksCount = u8(raw, c++);
        byte[] blockchainKey32 = null;
        byte[] clientKey32 = null;
        long paidLimitBytes = 0L;
        int forkCount = 0;
        List<String> accessServers = new ArrayList<>();

        for (int i = 0; i < blocksCount; i++) {
            if (c + 2 > recordLen) return null;
            int blockType = u8(raw, c++);
            int blockVer = u8(raw, c++);
            if (blockVer != 0) return null;

            if (blockType == 1) {
                if (c + 32 > recordLen) return null;
                c += 32; // root_key
                continue;
            }
            if (blockType == 2) {
                if (c + 32 > recordLen) return null;
                clientKey32 = slice(raw, c, 32);
                c += 32;
                continue;
            }

            if (c + 2 > recordLen) return null;
            int payloadLen = u16le(raw, c);
            c += 2;
            int payloadEnd = c + payloadLen;
            if (payloadEnd < c || payloadEnd > recordLen) return null;

            if (blockType == 3) {
                if (c + 2 > payloadEnd) return null;
                forkCount = u16le(raw, c);
                c += 2;
                if (forkCount <= 0) return null;
                for (int j = 0; j < forkCount; j++) {
                    if (c + 44 > payloadEnd) return null;
                    blockchainKey32 = slice(raw, c, 32);
                    c += 32;
                    c += 8; // fork created_at_ms
                    paidLimitBytes = u32le(raw, c);
                    c += 4;
                }
                if (c != payloadEnd) return null;
            } else if (blockType == 30) {
                // Server profile is not needed for auth parsing; validate/skip its payload.
                c = payloadEnd;
            } else if (blockType == 40) {
                if (c >= payloadEnd) return null;
                int accessCount = u8(raw, c++);
                if (accessCount > 1) return null;
                for (int j = 0; j < accessCount; j++) {
                    if (c >= payloadEnd) return null;
                    int n = u8(raw, c++);
                    if (c + n > payloadEnd) return null;
                    String accessServerLogin = new String(raw, c, n, StandardCharsets.UTF_8);
                    c += n;
                    String normalized = normalizeLogin(accessServerLogin);
                    if (normalized != null && !accessServers.contains(normalized)
                            && accessServers.size() < MAX_EFFECTIVE_ACCESS_SERVERS) {
                        accessServers.add(normalized);
                    }
                }
                if (c != payloadEnd) return null;
            } else {
                // Unknown variable PDA 1.2 block: forward-compatible skip by payload_len.
                c = payloadEnd;
            }
            c = payloadEnd;
        }

        if (blockchainKey32 == null || clientKey32 == null || forkCount <= 0 || forkCount > 999) return null;
        String blockchainName = normalizeLogin(login) + "-" + String.format(Locale.ROOT, "%03d", forkCount);
        return new ParsedSolanaUser(
                login,
                blockchainName,
                Base64.getEncoder().encodeToString(blockchainKey32),
                Base64.getEncoder().encodeToString(clientKey32),
                paidLimitBytes,
                List.of(),
                accessServers
        );
    }


    private static ParsedServerProfile parseServerProfile(byte[] raw) {
        if (raw == null || raw.length < 9) return null;
        if (!MAGIC.equals(new String(raw, 0, 5, StandardCharsets.UTF_8))) return null;
        int major = u8(raw, 5);
        int minor = u8(raw, 6);
        if (major != 1 || minor != 0) return null;
        return parseServerProfileV12(raw);
    }

    private static ParsedServerProfile parseServerProfileV12(byte[] raw) {
        if (raw == null || raw.length < 128) return null;
        int recordLen = u16le(raw, 7);
        if (recordLen < 73 || recordLen > raw.length) return null;

        int c = 9 + 8 + 8 + 4 + 32;
        if (c >= recordLen) return null;
        int loginLen = u8(raw, c++);
        if (loginLen <= 0 || c + loginLen > recordLen) return null;
        String login = new String(raw, c, loginLen, StandardCharsets.UTF_8);
        c += loginLen;
        if (c >= recordLen) return null;
        int blocksCount = u8(raw, c++);

        boolean isServer = false;
        String serverAddress = "";
        for (int i = 0; i < blocksCount; i++) {
            if (c + 2 > recordLen) return null;
            int blockType = u8(raw, c++);
            int blockVer = u8(raw, c++);
            if (blockVer != 0) return null;
            if (blockType == 1 || blockType == 2) {
                if (c + 32 > recordLen) return null;
                c += 32;
                continue;
            }
            if (c + 2 > recordLen) return null;
            int payloadLen = u16le(raw, c);
            c += 2;
            int payloadEnd = c + payloadLen;
            if (payloadEnd < c || payloadEnd > recordLen) return null;

            if (blockType == 30) {
                if (c >= payloadEnd) return null;
                int addressCount = u8(raw, c++);
                if (addressCount != 1) return null;
                for (int j = 0; j < addressCount; j++) {
                    if (c + 3 > payloadEnd) return null;
                    c += 1; // address_format_type
                    c += 1; // address_format_version
                    int n = u8(raw, c++);
                    if (c + n > payloadEnd) return null;
                    String address = new String(raw, c, n, StandardCharsets.UTF_8);
                    c += n;
                    if (!isServer) {
                        isServer = true;
                        serverAddress = address;
                    }
                }
                if (c != payloadEnd) return null;
            }
            c = payloadEnd;
        }
        return new ParsedServerProfile(login, isServer, serverAddress, List.of());
    }


    private static String normalizeLogin(String login) {
        if (login == null) return null;
        String s = login.trim();
        if (s.isEmpty()) return null;
        return s.toLowerCase(Locale.ROOT);
    }

    private static int u8(byte[] b, int o) { return b[o] & 0xFF; }
    private static int u16le(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8);
    }
    private static long u32le(byte[] b, int o) {
        return ((long) b[o] & 0xFFL)
                | (((long) b[o + 1] & 0xFFL) << 8)
                | (((long) b[o + 2] & 0xFFL) << 16)
                | (((long) b[o + 3] & 0xFFL) << 24);
    }
    private static long u64le(byte[] b, int o) {
        long out = 0L;
        for (int i = 0; i < 8; i++) out |= ((long) (b[o + i] & 0xFF)) << (8 * i);
        return out;
    }
    private static byte[] slice(byte[] b, int o, int len) {
        byte[] out = new byte[len];
        System.arraycopy(b, o, out, 0, len);
        return out;
    }

    // Вспомогательная base58-конверсия для других совместимых полей.
    private static String toBase58(byte[] input) {
        final char[] alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz".toCharArray();
        int zeros = 0;
        while (zeros < input.length && input[zeros] == 0) zeros++;
        byte[] tmp = new byte[input.length * 2];
        int j = tmp.length;
        int startAt = zeros;
        while (startAt < input.length) {
            int mod = divmod58(input, startAt);
            if (input[startAt] == 0) startAt++;
            tmp[--j] = (byte) alphabet[mod];
        }
        while (j < tmp.length && tmp[j] == alphabet[0]) j++;
        while (--zeros >= 0) tmp[--j] = (byte) alphabet[0];
        return new String(tmp, j, tmp.length - j, StandardCharsets.US_ASCII);
    }

    private static int divmod58(byte[] number, int startAt) {
        int remainder = 0;
        for (int i = startAt; i < number.length; i++) {
            int digit256 = number[i] & 0xFF;
            int temp = remainder * 256 + digit256;
            number[i] = (byte) (temp / 58);
            remainder = temp % 58;
        }
        return remainder;
    }

    private static boolean constantTimeEquals(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        int diff = 0;
        for (int i = 0; i < a.length; i++) diff |= a[i] ^ b[i];
        return diff == 0;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private record ParsedSolanaUser(
            String login,
            String blockchainName,
            String blockchainKeyB64,
            String clientKeyB64,
            long paidLimitBytes,
            List<ParsedSessionRecord> sessions,
            List<String> accessServers
    ) {}

    private record ParsedSessionRecord(
            int sessionType,
            int sessionVersion,
            String sessionName,
            byte[] sessionPubKey32
    ) {}

    public record SessionTypeCheckResult(
            boolean hasPdaSessionRecord,
            boolean matchesRequestedType,
            int pdaSessionType,
            String sessionName
    ) {
        static SessionTypeCheckResult noRecord() {
            return new SessionTypeCheckResult(false, true, 0, "");
        }

        static SessionTypeCheckResult match(int pdaSessionType, String sessionName) {
            return new SessionTypeCheckResult(true, true, pdaSessionType, sessionName == null ? "" : sessionName);
        }

        static SessionTypeCheckResult mismatch(int pdaSessionType, String sessionName) {
            return new SessionTypeCheckResult(true, false, pdaSessionType, sessionName == null ? "" : sessionName);
        }
    }

    public record ParsedServerProfile(
            String login,
            boolean isServer,
            String serverAddress,
            List<String> syncServers
    ) {}

    public record ParsedServerRoute(
            String login,
            String serverAddress
    ) {}
}
