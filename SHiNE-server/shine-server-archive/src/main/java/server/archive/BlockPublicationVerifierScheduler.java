package server.archive;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import shine.db.dao.BlockPublicationsDAO;
import shine.db.dao.BlocksDAO;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Проверяет Turbo без загрузки или переподписи пользовательских блоков. */
public final class BlockPublicationVerifierScheduler {
    private static final Logger log = LoggerFactory.getLogger(BlockPublicationVerifierScheduler.class);
    private static final ObjectMapper json = new ObjectMapper();
    private static final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private static ScheduledExecutorService executor;
    private BlockPublicationVerifierScheduler() {}

    public static synchronized void startOrLog() {
        if (executor != null) return;
        String base = ArweaveBlocksConfig.load().syncTurboApiBase().replaceAll("/+$", "");
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "shine-block-publication-verifier"); t.setDaemon(true); return t;
        });
        executor.scheduleWithFixedDelay(() -> {
            try { verify(base); }
            catch (Exception e) { log.warn("Cannot verify pending Turbo publications", e); }
        }, 10, 30, TimeUnit.SECONDS);
    }

    private static void verify(String base) throws Exception {
        BlockPublicationsDAO dao = BlockPublicationsDAO.getInstance();
        long now = System.currentTimeMillis();
        List<BlockPublicationsDAO.Row> rows = dao.due(100, now);
        for (BlockPublicationsDAO.Row row : rows) {
            try {
                boolean content = row.contentConfirmed() || available(base, row.contentId());
                boolean core = row.coreConfirmed() || available(base, row.coreId());
                if (content || core) dao.verified(row, content, core, now);
                else dao.attempted(row, "Turbo ещё не видит подписанную пару", now);
                if (content && core) BlocksDAO.getInstance().markArweavePublished(
                        List.of(java.util.Base64.getUrlDecoder().decode(row.coreId())), now);
            } catch (Exception e) { dao.attempted(row, e.getMessage(), now); }
        }
    }

    private static boolean available(String base, String id) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/tx/" + id + "/status"))
                .timeout(Duration.ofSeconds(15)).GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() == 404) return false;
        if (res.statusCode() != 200) throw new IllegalStateException("Turbo status HTTP " + res.statusCode());
        JsonNode node = json.readTree(res.body());
        String status = node.path("status").asText("");
        return status.equals("PENDING") || status.equals("CONFIRMED") || status.equals("BUNDLED") || status.equals("FINALIZED");
    }

    public static synchronized void close() {
        if (executor != null) executor.shutdownNow();
        executor = null;
    }
}
