package server.files;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import server.logic.ws_protocol.Base64Ws;
import server.logic.ws_protocol.JSON.utils.AuthKeyUtils;
import shine.db.dao.ActiveSessionsDAO;
import shine.db.entities.ActiveSessionEntry;
import utils.config.AppConfig;
import utils.crypto.Ed25519Util;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Публичное content-addressed хранилище SHiNE.
 *
 * Идентификатор объекта — lowercase hex SHA-256 исходных байтов. Сервер не хранит
 * имя, расширение, MIME или владельца внутри пути файла. Одинаковые байты всех
 * пользователей дедуплицируются в один объект: data/public-files/<sha256>.
 *
 * GET поддерживает HTTP Range для потокового просмотра видео без полной загрузки.
 * Проверка SHA-256 выполняется при PUT; GET/HEAD читают метаданные файла без
 * повторного хеширования всего содержимого. Caddy также может отдавать immutable
 * файлы напрямую, если настроен на корректную выдачу байтовых диапазонов и MIME.
 */
public final class PublicFileServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern FILE_ID_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    private static final String HEADER_SESSION_ID = "X-Shine-Session-Id";
    private static final String HEADER_TIME_MS = "X-Shine-Time-Ms";
    private static final String HEADER_CONTENT_LENGTH = "X-Shine-Content-Length";
    private static final String HEADER_SIGNATURE = "X-Shine-Signature";

    private static final long DEFAULT_MAX_BYTES = 512L * 1024L * 1024L;
    private static final long MAX_AUTH_SKEW_MS = 60_000L;

    private final boolean enabled;
    private final Path storageDir;
    private final long maxBytes;

    public PublicFileServlet() {
        AppConfig config = AppConfig.getInstance();
        this.enabled = readBoolean(config, "public.files.enabled", true);
        this.storageDir = Path.of(readString(config, "public.files.storageDir", "data/public-files"))
                .toAbsolutePath()
                .normalize();
        this.maxBytes = Math.max(1L, readLong(config, "public.files.maxBytes", DEFAULT_MAX_BYTES));
    }

    @Override
    protected void doOptions(HttpServletRequest req, HttpServletResponse resp) {
        applyCors(resp);
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @Override
    protected void doPut(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        applyCors(resp);
        if (!enabled) {
            writeError(resp, HttpServletResponse.SC_NOT_FOUND, "FILES_DISABLED", "Публичные файлы отключены на сервере");
            return;
        }

        String fileId = extractFileId(req);
        if (fileId == null) {
            writeError(resp, HttpServletResponse.SC_BAD_REQUEST, "BAD_FILE_ID", "Ожидается lowercase SHA-256 в URL /files/<sha256>");
            return;
        }

        UploadAuth auth;
        try {
            auth = readAndVerifyUploadAuth(req, fileId);
        } catch (AuthFailure failure) {
            writeError(resp, failure.httpStatus, failure.code, failure.getMessage());
            return;
        }

        if (auth.declaredLength > maxBytes) {
            writeError(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "FILE_TOO_LARGE", "Файл превышает лимит сервера");
            return;
        }

        Files.createDirectories(storageDir);
        Path target = safeTarget(fileId);
        if (target == null) {
            writeError(resp, HttpServletResponse.SC_BAD_REQUEST, "BAD_FILE_ID", "Некорректный SHA-256 файла");
            return;
        }

        if (Files.isRegularFile(target)) {
            StoredObjectCheck stored = verifyStoredObject(target, fileId);
            if (stored.valid()) {
                if (stored.size() != auth.declaredLength) {
                    writeError(resp, HttpServletResponse.SC_CONFLICT, "FILE_ID_CONFLICT", "Файл с таким SHA-256 уже существует с другим размером");
                    return;
                }
                ensurePublicReadable(target);
                writeUploadOk(resp, fileId, auth.declaredLength, true);
                return;
            }
            Files.deleteIfExists(target);
        }

        Path temp = Files.createTempFile(storageDir, ".public-upload-", ".tmp");
        boolean tempMoved = false;
        try {
            MessageDigest digest = sha256Digest();
            long actualLength = 0L;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream in = req.getInputStream(); OutputStream out = Files.newOutputStream(temp)) {
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    if (read == 0) continue;
                    actualLength += read;
                    if (actualLength > maxBytes || actualLength > auth.declaredLength) {
                        writeError(resp, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE, "FILE_TOO_LARGE", "Получено больше байтов, чем разрешено");
                        return;
                    }
                    digest.update(buffer, 0, read);
                    out.write(buffer, 0, read);
                }
            }

            if (actualLength != auth.declaredLength) {
                writeError(resp, HttpServletResponse.SC_BAD_REQUEST, "LENGTH_MISMATCH", "Размер загруженного файла не совпал с подписанным размером");
                return;
            }

            String actualId = HexFormat.of().formatHex(digest.digest());
            if (!Objects.equals(fileId, actualId)) {
                writeError(resp, HttpServletResponse.SC_BAD_REQUEST, "HASH_MISMATCH", "SHA-256 полученных байтов не совпал с адресом файла");
                return;
            }

            boolean alreadyExists = false;
            try {
                try {
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, target);
                }
                tempMoved = true;
            } catch (FileAlreadyExistsException race) {
                StoredObjectCheck stored = verifyStoredObject(target, fileId);
                if (stored.valid() && stored.size() == actualLength) {
                    alreadyExists = true;
                } else {
                    Files.deleteIfExists(target);
                    try {
                        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
                    } catch (AtomicMoveNotSupportedException ignored) {
                        Files.move(temp, target);
                    }
                    tempMoved = true;
                }
            }

            ensurePublicReadable(target);
            writeUploadOk(resp, fileId, actualLength, alreadyExists);
        } finally {
            if (!tempMoved) Files.deleteIfExists(temp);
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        serveFile(req, resp, false);
    }

    @Override
    protected void doHead(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        serveFile(req, resp, true);
    }

    private void serveFile(HttpServletRequest req, HttpServletResponse resp, boolean headOnly) throws IOException {
        applyCors(resp);
        if (!enabled) {
            writeError(resp, HttpServletResponse.SC_NOT_FOUND, "FILES_DISABLED", "Публичные файлы отключены на сервере");
            return;
        }

        String fileId = extractFileId(req);
        Path target = fileId == null ? null : safeTarget(fileId);
        // Не следуем по символическим ссылкам: без повторной проверки хеша GET не должен
        // иметь возможность прочитать посторонний файл из-за подмены пути.
        if (target == null || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            writeError(resp, HttpServletResponse.SC_NOT_FOUND, "FILE_NOT_FOUND", "Файл не найден");
            return;
        }

        long size = Files.size(target);
        String etag = "\"" + fileId + "\"";
        resp.setHeader("ETag", etag);
        resp.setHeader("Accept-Ranges", "bytes");
        resp.setHeader("Cache-Control", "public, max-age=31536000, immutable");
        resp.setHeader("Cross-Origin-Resource-Policy", "cross-origin");
        resp.setContentType(detectContentType(target));

        // По HTTP заголовок Range относится к GET. Для HEAD отдаём обычные
        // метаданные целого объекта, что нужно в том числе проверке вложений в UI.
        String rangeHeader = headOnly ? null : req.getHeader("Range");
        String ifRange = req.getHeader("If-Range");
        if (rangeHeader != null && ifRange != null && !ifRange.trim().equals(etag)) {
            rangeHeader = null; // неподтверждённая версия: отправляем обычный 200
        }
        ByteRange range = null;
        if (rangeHeader != null) {
            range = parseSingleRange(rangeHeader, size);
            if (range == null) {
                resp.setStatus(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
                resp.setHeader("Content-Range", "bytes */" + size);
                resp.setHeader("Content-Length", "0");
                return;
            }
        }

        long firstByte = range == null ? 0L : range.start();
        long byteCount = range == null ? size : range.length();
        resp.setStatus(range == null ? HttpServletResponse.SC_OK : HttpServletResponse.SC_PARTIAL_CONTENT);
        resp.setHeader("Content-Length", Long.toString(byteCount));
        if (range != null) resp.setHeader("Content-Range", "bytes " + range.start() + "-" + range.end() + "/" + size);
        if (headOnly || byteCount == 0) return;

        // Файловый канал позиционируется в начале запрошенного участка — не читаем
        // все предыдущие байты и не буферизуем видео целиком в памяти.
        try (FileChannel channel = FileChannel.open(target, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            channel.position(firstByte);
            OutputStream out = resp.getOutputStream();
            byte[] buffer = new byte[64 * 1024];
            long remaining = byteCount;
            while (remaining > 0) {
                ByteBuffer chunk = ByteBuffer.wrap(buffer, 0, (int) Math.min(buffer.length, remaining));
                int read = channel.read(chunk);
                if (read < 0) break; // файл мог быть удалён/усечён во время чтения
                if (read == 0) continue;
                out.write(buffer, 0, read);
                remaining -= read;
            }
        }
    }

    // Поддерживается один диапазон (стандартные запросы браузерных <video>).
    // Некорректные, составные или не удовлетворяемые диапазоны отвечают 416.
    static ByteRange parseSingleRange(String header, long size) {
        if (header == null || !header.startsWith("bytes=") || size <= 0) return null;
        String value = header.substring("bytes=".length()).trim();
        if (value.indexOf(',') >= 0) return null;
        int dash = value.indexOf('-');
        if (dash < 0 || dash != value.lastIndexOf('-')) return null;
        String first = value.substring(0, dash).trim();
        String last = value.substring(dash + 1).trim();
        if (first.isEmpty() && last.isEmpty()) return null;
        try {
            if (first.isEmpty()) {
                long suffixBytes = Long.parseLong(last);
                if (suffixBytes <= 0) return null;
                return new ByteRange(size - Math.min(suffixBytes, size), size - 1);
            }
            long start = Long.parseLong(first);
            if (start < 0 || start >= size) return null;
            long end = last.isEmpty() ? size - 1 : Long.parseLong(last);
            if (end < start) return null;
            return new ByteRange(start, Math.min(end, size - 1));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    // Объекты на диске не имеют расширений. Тип распознаём по сигнатуре первых
    // байтов; обычные файлы по-прежнему отдаются как application/octet-stream.
    private static String detectContentType(Path target) throws IOException {
        byte[] signature = new byte[16];
        int count;
        try (InputStream in = Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)) {
            count = in.read(signature);
        }
        if (count >= 12 && signature[4] == 'f' && signature[5] == 't'
                && signature[6] == 'y' && signature[7] == 'p') {
            return "video/mp4";
        }
        if (count >= 4 && (signature[0] & 0xff) == 0x1a && (signature[1] & 0xff) == 0x45
                && (signature[2] & 0xff) == 0xdf && (signature[3] & 0xff) == 0xa3) {
            return "video/webm";
        }
        if (count >= 4 && signature[0] == 'O' && signature[1] == 'g'
                && signature[2] == 'g' && signature[3] == 'S') return "video/ogg";
        if (count >= 12 && signature[0] == 'R' && signature[1] == 'I'
                && signature[2] == 'F' && signature[3] == 'F'
                && signature[8] == 'A' && signature[9] == 'V'
                && signature[10] == 'I' && signature[11] == ' ') return "video/x-msvideo";
        return "application/octet-stream";
    }

    record ByteRange(long start, long end) {
        long length() { return end - start + 1; }
    }

    private static StoredObjectCheck verifyStoredObject(Path target, String expectedFileId) throws IOException {
        MessageDigest digest = sha256Digest();
        long size = 0L;
        byte[] buffer = new byte[64 * 1024];
        try (InputStream in = Files.newInputStream(target)) {
            int read;
            while ((read = in.read(buffer)) >= 0) {
                if (read == 0) continue;
                size += read;
                digest.update(buffer, 0, read);
            }
        }
        String actual = HexFormat.of().formatHex(digest.digest());
        return new StoredObjectCheck(Objects.equals(expectedFileId, actual), size);
    }

    /** Authorize a signed preparation request without exposing the session key. */
    static void verifyR2Prepare(HttpServletRequest req, String root, long size, String mime) throws IOException {
        String sessionId = req.getHeader("X-Shine-Session-Id");
        String timeRaw = req.getHeader("X-Shine-Time-Ms");
        String signatureRaw = req.getHeader("X-Shine-Signature");
        if (sessionId == null || timeRaw == null || signatureRaw == null) throw new SecurityException("Missing signed session headers");
        try {
            long timeMs = Long.parseLong(timeRaw);
            if (Math.abs(System.currentTimeMillis() - timeMs) > MAX_AUTH_SKEW_MS) throw new SecurityException("Expired signature");
            ActiveSessionEntry session = ActiveSessionsDAO.getInstance().getBySessionId(sessionId);
            if (session == null || session.getSessionKey() == null || session.getSessionKey().isBlank()) throw new SecurityException("Session not found");
            byte[] signature = Base64Ws.decodeLen(signatureRaw, Ed25519Util.SIGNATURE_LEN, "signature");
            byte[] publicKey = AuthKeyUtils.parseEd25519PublicKey(session.getSessionKey(), "sessionKey");
            String preimage = "PUBLIC_R2_PREPARE_V1:" + sessionId + ':' + root + ':' + size + ':' + mime + ':' + timeMs;
            if (!Ed25519Util.verify(preimage.getBytes(StandardCharsets.UTF_8), signature, publicKey)) throw new SecurityException("Invalid signature");
        } catch (SQLException e) {
            throw new IOException("Session database unavailable", e);
        } catch (RuntimeException e) {
            throw new SecurityException("Invalid upload authorization", e);
        }
    }

    private UploadAuth readAndVerifyUploadAuth(HttpServletRequest req, String fileId) throws AuthFailure {
        String sessionId = requiredHeader(req, HEADER_SESSION_ID);
        String timeRaw = requiredHeader(req, HEADER_TIME_MS);
        String lengthRaw = requiredHeader(req, HEADER_CONTENT_LENGTH);
        String signatureRaw = requiredHeader(req, HEADER_SIGNATURE);

        long timeMs;
        long declaredLength;
        try {
            timeMs = Long.parseLong(timeRaw);
            declaredLength = Long.parseLong(lengthRaw);
        } catch (NumberFormatException badNumber) {
            throw new AuthFailure(HttpServletResponse.SC_BAD_REQUEST, "BAD_UPLOAD_HEADERS", "Некорректные числовые заголовки загрузки");
        }
        if (declaredLength <= 0L) {
            throw new AuthFailure(HttpServletResponse.SC_BAD_REQUEST, "BAD_UPLOAD_LENGTH", "Файл должен содержать хотя бы один байт");
        }
        long nowMs = System.currentTimeMillis();
        if (timeMs < nowMs - MAX_AUTH_SKEW_MS || timeMs > nowMs + MAX_AUTH_SKEW_MS) {
            throw new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "UPLOAD_AUTH_EXPIRED", "Подпись загрузки устарела");
        }

        ActiveSessionEntry session;
        try {
            session = ActiveSessionsDAO.getInstance().getBySessionId(sessionId);
        } catch (SQLException dbError) {
            throw new AuthFailure(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "SESSION_LOOKUP_FAILED", "Не удалось проверить пользовательскую сессию");
        }
        if (session == null || session.getSessionKey() == null || session.getSessionKey().isBlank()) {
            throw new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "SESSION_NOT_FOUND", "Активная сессия не найдена");
        }

        byte[] signature;
        byte[] publicKey;
        try {
            signature = Base64Ws.decodeLen(signatureRaw, Ed25519Util.SIGNATURE_LEN, "signature");
            publicKey = AuthKeyUtils.parseEd25519PublicKey(session.getSessionKey(), "sessionKey");
        } catch (RuntimeException badKey) {
            throw new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "BAD_UPLOAD_SIGNATURE", "Некорректная подпись загрузки");
        }

        String preimage = uploadPreimage(sessionId, fileId, declaredLength, timeMs);
        if (!Ed25519Util.verify(preimage.getBytes(StandardCharsets.UTF_8), signature, publicKey)) {
            throw new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "BAD_UPLOAD_SIGNATURE", "Подпись загрузки не прошла проверку");
        }
        return new UploadAuth(declaredLength);
    }

    private static String uploadPreimage(String sessionId, String fileId, long size, long timeMs) {
        return "PUBLIC_FILE_UPLOAD_V1:" + sessionId + ':' + fileId + ':' + size + ':' + timeMs;
    }

    private String extractFileId(HttpServletRequest req) {
        String pathInfo = String.valueOf(req.getPathInfo() == null ? "" : req.getPathInfo()).trim();
        if (!pathInfo.startsWith("/") || pathInfo.indexOf('/', 1) >= 0) return null;
        String fileId = pathInfo.substring(1);
        return FILE_ID_PATTERN.matcher(fileId).matches() ? fileId : null;
    }

    private Path safeTarget(String fileId) {
        if (fileId == null || !FILE_ID_PATTERN.matcher(fileId).matches()) return null;
        Path target = storageDir.resolve(fileId).normalize();
        return target.getParent() != null && target.getParent().equals(storageDir) ? target : null;
    }

    private static String requiredHeader(HttpServletRequest req, String name) throws AuthFailure {
        String value = req.getHeader(name);
        if (value == null || value.isBlank()) {
            throw new AuthFailure(HttpServletResponse.SC_UNAUTHORIZED, "MISSING_UPLOAD_AUTH", "Не хватает заголовка " + name);
        }
        return value.trim();
    }

    private static void ensurePublicReadable(Path target) throws IOException {
        try {
            Files.setPosixFilePermissions(target, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.GROUP_READ,
                    PosixFilePermission.OTHERS_READ
            ));
        } catch (UnsupportedOperationException ignored) {
            // Не-POSIX FS: доступом управляет сама файловая система.
        }
    }

    private static MessageDigest sha256Digest() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IOException("SHA-256 недоступен", impossible);
        }
    }

    private static boolean readBoolean(AppConfig config, String key, boolean fallback) {
        String value = config.getParam(key);
        return value == null || value.isBlank() ? fallback : Boolean.parseBoolean(value.trim());
    }

    private static long readLong(AppConfig config, String key, long fallback) {
        String value = config.getParam(key);
        if (value == null || value.isBlank()) return fallback;
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String readString(AppConfig config, String key, String fallback) {
        String value = config.getParam(key);
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static void applyCors(HttpServletResponse resp) {
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Access-Control-Allow-Methods", "GET, HEAD, PUT, OPTIONS");
        resp.setHeader("Access-Control-Allow-Headers",
                "Content-Type, Range, If-Range, X-Shine-Session-Id, X-Shine-Time-Ms, X-Shine-Content-Length, X-Shine-Signature");
        resp.setHeader("Access-Control-Expose-Headers", "Content-Length, ETag, Accept-Ranges, Content-Range, Content-Type");
        resp.setHeader("Vary", "Origin");
    }

    private static void writeUploadOk(HttpServletResponse resp, String fileId, long size, boolean alreadyExists) throws IOException {
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("ok", true);
        payload.put("fileId", fileId);
        payload.put("sha256", fileId);
        payload.put("size", size);
        payload.put("alreadyExists", alreadyExists);
        writeJson(resp, HttpServletResponse.SC_OK, payload);
    }

    private static void writeError(HttpServletResponse resp, int status, String code, String message) throws IOException {
        ObjectNode payload = MAPPER.createObjectNode();
        payload.put("ok", false);
        payload.put("error", code);
        payload.put("message", message);
        writeJson(resp, status, payload);
    }

    private static void writeJson(HttpServletResponse resp, int status, ObjectNode payload) throws IOException {
        resp.setStatus(status);
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json;charset=UTF-8");
        MAPPER.writeValue(resp.getOutputStream(), payload);
    }

    private record StoredObjectCheck(boolean valid, long size) {}
    private record UploadAuth(long declaredLength) {}

    private static final class AuthFailure extends Exception {
        private final int httpStatus;
        private final String code;

        private AuthFailure(int httpStatus, String code, String message) {
            super(message);
            this.httpStatus = httpStatus;
            this.code = code;
        }
    }
}
