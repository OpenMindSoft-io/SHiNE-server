package sync.source.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import sync.model.ProgramAccountUpdate;
import sync.model.SnapshotResult;

import java.io.IOException;
import java.time.Duration;
import java.util.*;

public final class SolanaRpcClient
        implements AutoCloseable {

    private static final Logger log =
            LoggerFactory.getLogger(
                    SolanaRpcClient.class
            );

    private static final MediaType JSON =
            MediaType.get("application/json");

    private static final int SIGNATURE_PAGE_SIZE =
            1000;

    private static final int ACCOUNT_BATCH_SIZE =
            100;

    private final String rpcUrl;
    private final String programId;
    private final String commitment;
    private final ObjectMapper mapper =
            new ObjectMapper();
    private final OkHttpClient httpClient =
            new OkHttpClient.Builder()
                    .callTimeout(Duration.ofMinutes(2))
                    .build();

    public SolanaRpcClient(
            String rpcUrl,
            String programId,
            String commitment
    ) {
        this.rpcUrl = rpcUrl;
        this.programId = programId;
        this.commitment = commitment;
    }

    public SnapshotResult loadFullSnapshot()
            throws IOException {

        log.info(
                "Requesting full snapshot via getProgramAccounts. programId={}",
                programId
        );

        Map<String, Object> payload =
                Map.of(
                        "jsonrpc", "2.0",
                        "id", 100,
                        "method", "getProgramAccounts",
                        "params", List.of(
                                programId,
                                Map.of(
                                        "encoding", "base64",
                                        "commitment", commitment,
                                        "withContext", true
                                )
                        )
                );

        JsonNode root =
                executeRpc(payload);

        log.info(
                "Full snapshot RPC response received. Parsing account list..."
        );

        JsonNode result =
                root.path("result");

        long snapshotSlot =
                result.path("context")
                        .path("slot")
                        .asLong(-1);

        if (snapshotSlot < 0) {
            throw new IOException(
                    "Missing context.slot in getProgramAccounts"
            );
        }

        JsonNode values =
                result.path("value");

        if (!values.isArray()) {
            throw new IOException(
                    "Unexpected getProgramAccounts response"
            );
        }

        List<ProgramAccountUpdate> accounts =
                new ArrayList<>();

        for (JsonNode item : values) {

            JsonNode account =
                    item.path("account");

            JsonNode data =
                    account.path("data");

            if (!data.isArray()
                    || data.isEmpty()) {
                continue;
            }

            accounts.add(
                    parseAccount(
                            item.path("pubkey")
                                    .asText(),
                            account,
                            snapshotSlot
                    )
            );
        }

        log.info(
                "Full snapshot RPC parsed. accounts={} snapshotSlot={}",
                accounts.size(),
                snapshotSlot
        );

        return new SnapshotResult(
                snapshotSlot,
                accounts
        );
    }

    public SignatureFetchResult getSignaturesForAddressSince(
            String address,
            String knownSignature
    ) throws IOException {

        List<SignatureRecord> signatures =
                new ArrayList<>();

        String before =
                null;

        boolean anchorFound =
                knownSignature == null;

        while (true) {

            Map<String, Object> options =
                    new LinkedHashMap<>();

            options.put(
                    "limit",
                    SIGNATURE_PAGE_SIZE
            );

            options.put(
                    "commitment",
                    commitment
            );

            if (before != null) {
                options.put(
                        "before",
                        before
                );
            }

            Map<String, Object> payload =
                    Map.of(
                            "jsonrpc", "2.0",
                            "id", 103,
                            "method", "getSignaturesForAddress",
                            "params", List.of(
                                    address,
                                    options
                            )
                    );

            JsonNode root =
                    executeRpc(payload);

            JsonNode values =
                    root.path("result");

            if (!values.isArray()) {
                throw new IOException(
                        "Unexpected getSignaturesForAddress response"
                );
            }

            if (values.isEmpty()) {
                break;
            }

            for (JsonNode item : values) {

                String signature =
                        item.path("signature")
                                .asText("");

                if (signature.isBlank()) {
                    continue;
                }

                if (knownSignature != null
                        && knownSignature.equals(signature)) {
                    anchorFound = true;
                    return new SignatureFetchResult(
                            signatures,
                            true
                    );
                }

                Long blockTime =
                        item.hasNonNull("blockTime")
                                ? item.get("blockTime").asLong()
                                : null;

                signatures.add(
                        new SignatureRecord(
                                signature,
                                item.path("slot")
                                        .asLong(-1),
                                blockTime,
                                item.hasNonNull("err"),
                                item.path("err").toString()
                        )
                );
            }

            JsonNode last =
                    values.get(values.size() - 1);

            before =
                    last.path("signature")
                            .asText("");

            if (before.isBlank()
                    || values.size() < SIGNATURE_PAGE_SIZE) {
                break;
            }
        }

        return new SignatureFetchResult(
                signatures,
                anchorFound
        );
    }

    public JsonNode getTransactionJsonParsed(
            String signature
    ) throws IOException {

        Map<String, Object> payload =
                Map.of(
                        "jsonrpc", "2.0",
                        "id", 104,
                        "method", "getTransaction",
                        "params", List.of(
                                signature,
                                Map.of(
                                        "encoding",
                                        "jsonParsed",
                                        "commitment",
                                        commitment,
                                        "maxSupportedTransactionVersion",
                                        0
                                )
                        )
                );

        JsonNode root =
                executeRpc(payload);

        JsonNode result =
                root.get("result");

        if (result == null
                || result.isNull()) {
            return null;
        }

        return result;
    }

    public long getCurrentSlot()
            throws IOException {

        Map<String, Object> payload =
                Map.of(
                        "jsonrpc", "2.0",
                        "id", 101,
                        "method", "getSlot",
                        "params", List.of(
                                Map.of(
                                        "commitment",
                                        commitment
                                )
                        )
                );

        JsonNode root =
                executeRpc(payload);

        long slot =
                root.path("result")
                        .asLong(-1);

        if (slot < 0) {
            throw new IOException(
                    "Invalid getSlot response"
            );
        }

        return slot;
    }

    public AccountBatchResult getCurrentAccounts(
            Collection<String> addresses,
            long recoverySlot
    ) throws IOException {

        List<ProgramAccountUpdate> updates =
                new ArrayList<>();

        List<String> missingAddresses =
                new ArrayList<>();

        List<String> addressList =
                new ArrayList<>(addresses);

        for (int offset = 0;
             offset < addressList.size();
             offset += ACCOUNT_BATCH_SIZE) {

            int end =
                    Math.min(
                            offset + ACCOUNT_BATCH_SIZE,
                            addressList.size()
                    );

            List<String> batch =
                    addressList.subList(
                            offset,
                            end
                    );

            Map<String, Object> payload =
                    Map.of(
                            "jsonrpc", "2.0",
                            "id", 105,
                            "method", "getMultipleAccounts",
                            "params", List.of(
                                    batch,
                                    Map.of(
                                            "encoding",
                                            "base64",
                                            "commitment",
                                            commitment
                                    )
                            )
                    );

            JsonNode root =
                    executeRpc(payload);

            JsonNode values =
                    root.path("result")
                            .path("value");

            if (!values.isArray()) {
                throw new IOException(
                        "Unexpected getMultipleAccounts response"
                );
            }

            if (values.size() != batch.size()) {
                throw new IOException(
                        "Unexpected getMultipleAccounts account count"
                );
            }

            for (int i = 0; i < batch.size(); i++) {

                String address =
                        batch.get(i);

                JsonNode account =
                        values.get(i);

                if (account == null
                        || account.isNull()) {
                    missingAddresses.add(address);
                    continue;
                }

                String owner =
                        account.path("owner")
                                .asText("");

                if (!programId.equals(owner)) {
                    continue;
                }

                JsonNode data =
                        account.path("data");

                if (!data.isArray()
                        || data.isEmpty()) {
                    throw new IOException(
                            "Unexpected account.data format for "
                                    + address
                    );
                }

                updates.add(
                        parseAccount(
                                address,
                                account,
                                recoverySlot
                        )
                );
            }
        }

        return new AccountBatchResult(
                updates,
                missingAddresses
        );
    }

    public long getFirstAvailableBlock()
            throws IOException {

        Map<String, Object> payload =
                Map.of(
                        "jsonrpc", "2.0",
                        "id", 102,
                        "method", "getFirstAvailableBlock"
                );

        JsonNode root =
                executeRpc(payload);

        return root.path("result")
                .asLong(-1);
    }

    public List<SignatureInfo> getSignaturesAfterSlot(
            long fromSlot,
            long targetSlot
    ) throws IOException {

        List<SignatureInfo> signatures =
                new ArrayList<>();

        String before =
                null;

        boolean lowerBoundaryReached =
                false;

        while (!lowerBoundaryReached) {

            Map<String, Object> options =
                    new LinkedHashMap<>();

            options.put("limit", SIGNATURE_PAGE_SIZE);
            options.put("commitment", commitment);

            if (before != null) {
                options.put("before", before);
            }

            Map<String, Object> payload =
                    Map.of(
                            "jsonrpc", "2.0",
                            "id", 106,
                            "method", "getSignaturesForAddress",
                            "params", List.of(
                                    programId,
                                    options
                            )
                    );

            JsonNode root =
                    executeRpc(payload);

            JsonNode values =
                    root.path("result");

            if (!values.isArray()) {
                throw new IOException(
                        "Unexpected getSignaturesForAddress response"
                );
            }

            if (values.isEmpty()) {
                break;
            }

            for (JsonNode item : values) {

                long slot =
                        item.path("slot")
                                .asLong(-1);

                if (slot < 0) {
                    continue;
                }

                if (slot <= fromSlot) {
                    lowerBoundaryReached = true;
                    break;
                }

                if (slot > targetSlot) {
                    continue;
                }

                String signature =
                        item.path("signature")
                                .asText("");

                if (signature.isBlank()) {
                    continue;
                }

                JsonNode error =
                        item.get("err");

                if (error != null
                        && !error.isNull()) {
                    continue;
                }

                signatures.add(
                        new SignatureInfo(
                                signature,
                                slot
                        )
                );
            }

            JsonNode last =
                    values.get(values.size() - 1);

            before =
                    last.path("signature")
                            .asText("");

            if (before.isBlank()
                    || values.size() < SIGNATURE_PAGE_SIZE) {
                break;
            }
        }

        return signatures;
    }

    public Set<String> getTouchedAddresses(
            List<SignatureInfo> signatures
    ) throws IOException {

        Set<String> addresses =
                new LinkedHashSet<>();

        for (SignatureInfo signatureInfo : signatures) {

            JsonNode transaction =
                    getTransactionJsonParsed(
                            signatureInfo.signature()
                    );

            if (transaction == null
                    || transaction.isNull()) {
                throw new IOException(
                        "Transaction unavailable during recovery: "
                                + signatureInfo.signature()
                );
            }

            JsonNode accountKeys =
                    transaction.path("transaction")
                            .path("message")
                            .path("accountKeys");

            if (!accountKeys.isArray()) {
                throw new IOException(
                        "Missing accountKeys for transaction: "
                                + signatureInfo.signature()
                );
            }

            for (JsonNode keyNode : accountKeys) {

                String pubkey;

                if (keyNode.isTextual()) {
                    pubkey = keyNode.asText();
                } else {
                    pubkey = keyNode.path("pubkey")
                            .asText("");
                }

                if (!pubkey.isBlank()) {
                    addresses.add(pubkey);
                }
            }
        }

        addresses.remove(programId);
        return addresses;
    }

    private ProgramAccountUpdate parseAccount(
            String address,
            JsonNode account,
            long slot
    ) {

        JsonNode data =
                account.path("data");

        return new ProgramAccountUpdate(
                address,
                account.path("owner")
                        .asText(),
                account.path("lamports")
                        .asLong(),
                slot,
                data.get(0)
                        .asText(),
                account.path("executable")
                        .asBoolean(false),
                account.hasNonNull("rentEpoch")
                        ? account.get("rentEpoch").asLong()
                        : null
        );
    }

    private JsonNode executeRpc(
            Map<String, Object> payload
    ) throws IOException {

        Request request =
                new Request.Builder()
                        .url(rpcUrl)
                        .post(
                                RequestBody.create(
                                        mapper.writeValueAsBytes(payload),
                                        JSON
                                )
                        )
                        .build();

        try (Response response =
                     httpClient.newCall(request).execute()) {

            if (!response.isSuccessful()) {
                throw new IOException(
                        "Solana RPC HTTP error: " + response.code()
                );
            }

            ResponseBody body =
                    response.body();

            if (body == null) {
                throw new IOException(
                        "Solana RPC returned empty body"
                );
            }

            JsonNode root =
                    mapper.readTree(
                            body.string()
                    );

            if (root.has("error")) {
                throw new IOException(
                        "Solana RPC error: " + root.get("error")
                );
            }

            return root;
        }
    }

    @Override
    public void close() {

        httpClient.dispatcher()
                .executorService()
                .shutdown();
        httpClient.connectionPool()
                .evictAll();
    }

    public record SignatureRecord(
            String signature,
            long slot,
            Long blockTime,
            boolean failed,
            String errorJson
    ) {
    }

    public record SignatureFetchResult(
            List<SignatureRecord> signatures,
            boolean anchorFound
    ) {
    }

    public record AccountBatchResult(
            List<ProgramAccountUpdate> updates,
            List<String> missingAddresses
    ) {
    }

    public record SignatureInfo(
            String signature,
            long slot
    ) {
    }
}
