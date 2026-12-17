package server.archive.registration;

import shine.db.DbController;
import sync.util.Base58Util;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Base64;

/** Только верифицированный сертификат. Локальная БД — проекция Arweave/Solana. */
public final class VerifiedFreeRegistrationImporter {
    public enum Provenance { TURBO_ACCEPTED, ARWEAVE_CONFIRMED }
    public record ImportResult(String login, String dataItemId, boolean alreadyImported, Provenance provenance) {}
    private final boolean allowEmailReuse;

    public VerifiedFreeRegistrationImporter() {
        this(false);
    }

    public VerifiedFreeRegistrationImporter(boolean allowEmailReuse) {
        this.allowEmailReuse = allowEmailReuse;
    }

    /** Предварительная проверка ДО Turbo: не расходовать кредиты на чужую/битую запись. */
    public FreeRegistrationCertificateV1.Verified validateForUpload(byte[] raw) throws Exception {
        if (raw == null || raw.length < 200 || raw.length > 16_384)
            throw new IllegalArgumentException("Invalid registration size");
        blockchain.Ans104DataItem item = new blockchain.Ans104DataItem(raw);
        String login = extractCanonicalLogin(item);
        try (Connection c = DbController.getInstance().getConnection()) {
            String namespace = login.substring(login.indexOf('@') + 1);
            var cert = FreeRegistrationCertificateV1.verify(raw, readRegistrar(c, namespace, login));
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT free_data_item_id FROM user_identity_current WHERE normalized_login=?")) {
                ps.setString(1, login.toLowerCase(java.util.Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && !cert.idBase64Url().equals(rs.getString(1)))
                        throw new IllegalArgumentException("Login is already registered");
                }
            }
            if (!allowEmailReuse) {
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT data_item_id FROM free_registration_certificate WHERE email_sha256=?")) {
                    ps.setBytes(1, cert.emailSha256());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next() && !cert.idBase64Url().equals(rs.getString(1)))
                            throw new IllegalArgumentException("Email hash belongs to another account");
                    }
                }
            }
            return cert;
        }
    }

    /** Единая точка импорта: один и тот же raw ANS-104 из Turbo и Arweave. */
    public ImportResult importSigned(byte[] raw, Provenance provenance) throws Exception {
        if (raw == null || raw.length > 16_384 || raw.length < 200)
            throw new IllegalArgumentException("Invalid registration data item size");
        // Сначала разбираем/проверяем структурный контейнер, затем сверяем owner с on-chain namespace.
        blockchain.Ans104DataItem item = new blockchain.Ans104DataItem(raw);
        String login = extractCanonicalLogin(item);
        String namespace = login.substring(login.indexOf('@') + 1);
        try (Connection c = DbController.getInstance().getConnection()) {
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                byte[] registrar = readRegistrar(c, namespace, login);
                FreeRegistrationCertificateV1.Verified cert = FreeRegistrationCertificateV1.verify(raw, registrar);
                String id = cert.idBase64Url();
                String publication = provenance == Provenance.ARWEAVE_CONFIRMED ? "ARWEAVE_CONFIRMED" : "TURBO_ACCEPTED";
                long now = System.currentTimeMillis();
                // Защита от коллизий и двойного импорта: имя и email захвачены индексами UNIQUE.
                try (PreparedStatement check = c.prepareStatement("""
                    SELECT f.raw_signed_data_item, f.publication_status, u.root_key, u.client_key,
                           u.blockchain_key FROM free_registration_certificate f
                    JOIN user_identity_current u ON u.login=f.login
                    WHERE f.data_item_id=? FOR UPDATE OF f
                    """)) {
                    check.setString(1, id);
                    try (ResultSet r = check.executeQuery()) {
                        if (r.next()) {
                            if (!Arrays.equals(raw, r.getBytes(1)))
                                throw new SQLException("DataItem id collision with different raw bytes");
                            if (!r.getString(3).equals(Base58Util.encode(cert.rootKey())) ||
                                !r.getString(4).equals(Base58Util.encode(cert.clientKey())) ||
                                !r.getString(5).equals(Base58Util.encode(cert.blockchainKey())))
                                throw new SQLException("Accepted identity keys conflict with certificate");
                            if (provenance == Provenance.ARWEAVE_CONFIRMED) {
                                try (PreparedStatement up = c.prepareStatement("""
                                    UPDATE free_registration_certificate SET publication_status='ARWEAVE_CONFIRMED',last_seen_at_ms=?
                                    WHERE data_item_id=?
                                    """)) {
                                    up.setLong(1, now); up.setString(2, id); up.executeUpdate();
                                }
                            }
                            c.commit();
                            return new ImportResult(login, id, true, provenance);
                        }
                    }
                }
                try (PreparedStatement insert = c.prepareStatement("""
                    INSERT INTO user_identity_current (
                       login, normalized_login, namespace, registration_source, registration_status,
                       solana_pda_address, free_data_item_id, root_key, client_key, blockchain_key,
                       blockchain_name, is_server, registered_at_ms, updated_at_ms)
                    VALUES (?, ?, ?, 'ARWEAVE', 'FREE_CERT', NULL, ?, ?, ?, ?, ?, false, ?, ?)
                    """)) {
                    insert.setString(1, login); insert.setString(2, login.toLowerCase(java.util.Locale.ROOT)); insert.setString(3, namespace);
                    insert.setString(4, id); insert.setString(5, Base58Util.encode(cert.rootKey()));
                    insert.setString(6, Base58Util.encode(cert.clientKey()));
                    insert.setString(7, Base58Util.encode(cert.blockchainKey()));
                    insert.setString(8, login.toLowerCase(java.util.Locale.ROOT) + "-001"); insert.setLong(9, now); insert.setLong(10, now);
                    insert.executeUpdate();
                }
                // blockchain_state — обязательная runtime-проекция новой цепочки.
                // Без неё первый пользовательский AddBlock (например, «О себе») будет
                // отклонён ещё до проверки подписи.
                try (PreparedStatement insert = c.prepareStatement("""
                    INSERT INTO blockchain_state_store (
                        login, fork_number, blockchain_key, size_limit, file_size_bytes,
                        last_block_number, last_block_hash, updated_at_ms)
                    VALUES (?, 1, ?, 0, 0, -1, ?, ?)
                    """)) {
                    // blockchain_state — техническая проекция chain: её ключ
                    // совпадает с normalized_login и blockchain_name, а не с
                    // отображаемым написанием login в сертификате.
                    insert.setString(1, login.toLowerCase(java.util.Locale.ROOT));
                    // blockchain_state — runtime-слой: его ключ всегда Base64(32),
                    // как и у пользователей, импортированных из Solana PDA.
                    insert.setString(2, Base64.getEncoder().encodeToString(cert.blockchainKey()));
                    insert.setBytes(3, new byte[32]);
                    insert.setLong(4, now);
                    insert.executeUpdate();
                }
                try (PreparedStatement insert = c.prepareStatement("""
                    INSERT INTO free_registration_certificate (
                        data_item_id, login, namespace, email_sha256, inner_signature,
                        raw_signed_data_item, publication_status, registered_at_ms, last_seen_at_ms)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """)) {
                    insert.setString(1, id); insert.setString(2, login); insert.setString(3, namespace);
                    insert.setBytes(4, cert.emailSha256()); insert.setBytes(5, cert.innerSignature());
                    insert.setBytes(6, raw); insert.setString(7, publication);
                    insert.setLong(8, now); insert.setLong(9, now); insert.executeUpdate();
                }
                c.commit();
                return new ImportResult(login, id, false, provenance);
            } catch (Exception e) {
                c.rollback(); throw e;
            } finally { c.setAutoCommit(oldAutoCommit); }
        }
    }

    private static String extractCanonicalLogin(blockchain.Ans104DataItem item) {
        boolean marker = item.tags().contains(new blockchain.Ans104DataItem.Tag("t", "reg"));
        if (!marker) throw new IllegalArgumentException("Not a registration DataItem");
        byte[] bytes = item.data();
        if (bytes.length < 3 || bytes[0] != 1 || bytes[1] != 0) throw new IllegalArgumentException("Bad certificate header");
        int len = bytes[2] & 0xff;
        if (len < 3 || len > 30 || bytes.length < 3 + len + 96 + 64 + 32)
            throw new IllegalArgumentException("Invalid certificate login length");
        return FreeRegistrationCertificateV1.validateLogin(
            new String(bytes, 3, len, java.nio.charset.StandardCharsets.UTF_8));
    }

    private static byte[] readRegistrar(Connection c, String namespace, String login) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("""
            SELECT registrar_pubkey, min_localpart_len, default_server_login
            FROM shine_namespace_current WHERE namespace=? AND namespace_type=2
            """)) {
            ps.setString(1, namespace);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalStateException("Unknown/free namespace not yet synchronized");
                if (login.indexOf('@') < rs.getInt("min_localpart_len"))
                    throw new IllegalArgumentException("Login shorter than namespace minimum");
                if (rs.getString("default_server_login") == null || rs.getString("default_server_login").isBlank())
                    throw new IllegalArgumentException("Namespace has no access server");
                byte[] key = Base58Util.decode(rs.getString("registrar_pubkey"));
                if (key.length != 32) throw new IllegalArgumentException("Invalid registrar pubkey");
                return key;
            }
        }
    }
}
