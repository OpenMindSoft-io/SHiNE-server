package server.files;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;
import utils.config.AppConfig;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Выдача временных PUT в shine-dm. Сервер не получает ciphertext, AES-key и MIME исходного файла.
 * Идентификатор объекта: Base58(SHA-256(ciphertext)); доступ к GET — по публичному домену R2.
 */
public final class R2DmPrepareServlet extends HttpServlet {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern FILE_ID = Pattern.compile("^[1-9A-HJ-NP-Za-km-z]{32,44}$");
    private static final long MAX_OBJECT_BYTES = 64L * 1024L * 1024L + 16L;
    private static final String CONTENT_TYPE = "application/octet-stream";

    @Override protected void doOptions(HttpServletRequest req, HttpServletResponse resp) {
        cors(req, resp);
        resp.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    @Override protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        cors(req, resp);
        try {
            if (req.getContentLengthLong() > 2048) { fail(resp, 413, "Request too large"); return; }
            JsonNode input = JSON.readTree(req.getInputStream());
            if (input == null) { fail(resp, 400, "Missing JSON body"); return; }
            String fileId = input.path("fileId").asText("").trim();
            long size = input.path("size").asLong(-1L);
            if (!FILE_ID.matcher(fileId).matches() || size < 16 || size > MAX_OBJECT_BYTES) {
                fail(resp, 400, "Invalid ciphertext ID or size"); return;
            }
            try { DmFileServlet.verifyR2Prepare(req, fileId, size); }
            catch (SecurityException denied) { fail(resp, 401, "Unauthorized"); return; }
            String endpoint = setting("R2_ENDPOINT", "r2.endpoint");
            String accessKey = setting("R2_ACCESS_KEY_ID", "r2.accessKeyId");
            String secret = setting("R2_SECRET_ACCESS_KEY", "r2.secretAccessKey");
            String bucket = AppConfig.getInstance().getParam("r2.dmBucket");
            if (bucket == null || bucket.isBlank()) bucket = "shine-dm";
            if (endpoint == null || accessKey == null || secret == null) {
                fail(resp, 503, "R2 is not configured"); return;
            }
            var credentials = StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secret));
            var apiEndpoint = URI.create(endpoint);
            ObjectNode result = JSON.createObjectNode();
            result.put("fileUrl", R2FederatedPublicUrl.forObject("dm-files", fileId));
            try (S3Client s3 = S3Client.builder().region(Region.of("auto"))
                    .endpointOverride(apiEndpoint).credentialsProvider(credentials).forcePathStyle(true).build()) {
                try {
                    var head = s3.headObject(HeadObjectRequest.builder().bucket(bucket).key(fileId).build());
                    if (head.contentLength() != size) { fail(resp, 409, "Existing object size mismatch"); return; }
                    result.put("exists", true);
                } catch (software.amazon.awssdk.services.s3.model.S3Exception notFound) {
                    if (notFound.statusCode() != 404) throw notFound;
                    result.put("exists", false);
                    var put = PutObjectRequest.builder().bucket(bucket).key(fileId)
                            .contentType(CONTENT_TYPE).contentLength(size).ifNoneMatch("*").build();
                    try (S3Presigner signer = S3Presigner.builder().region(Region.of("auto"))
                            .endpointOverride(apiEndpoint).credentialsProvider(credentials)
                            .serviceConfiguration(software.amazon.awssdk.services.s3.S3Configuration.builder()
                                    .pathStyleAccessEnabled(true).build()).build()) {
                        var signed = signer.presignPutObject(PutObjectPresignRequest.builder()
                                .signatureDuration(Duration.ofMinutes(30)).putObjectRequest(put).build());
                        result.put("uploadUrl", signed.url().toString());
                        ObjectNode headers = result.putObject("requiredHeaders");
                        for (Map.Entry<String, List<String>> entry : signed.signedHeaders().entrySet()) {
                            // Content-Length браузер выставляет автоматически из Uint8Array.
                            if (!entry.getKey().equalsIgnoreCase("host")
                                    && !entry.getKey().equalsIgnoreCase("content-length")) {
                                headers.put(entry.getKey(), String.join(",", entry.getValue()));
                            }
                        }
                    }
                }
            }
            R2UploadAuditRecorder.record(req, true, fileId, size, result.path("exists").asBoolean(false));
            respond(resp, 200, result);
        } catch (Exception error) {
            getServletContext().log("R2 DM prepare failed", error);
            fail(resp, 503, "R2 DM upload preparation failed");
        }
    }

    private static String setting(String environment, String property) {
        String value = System.getenv(environment);
        if (value == null || value.isBlank()) value = AppConfig.getInstance().getParam(property);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void cors(HttpServletRequest req, HttpServletResponse resp) {
        // Подписанные запросы не используют cookie; интерфейс может работать на любом сервере федерации.
        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
        resp.setHeader("Access-Control-Allow-Headers", "Content-Type, X-Shine-Session-Id, X-Shine-Time-Ms, X-Shine-Signature");
    }

    private static void fail(HttpServletResponse resp, int status, String message) throws IOException {
        ObjectNode obj = JSON.createObjectNode(); obj.put("error", message); respond(resp, status, obj);
    }
    private static void respond(HttpServletResponse resp, int status, ObjectNode json) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(resp.getOutputStream(), json);
    }
}
