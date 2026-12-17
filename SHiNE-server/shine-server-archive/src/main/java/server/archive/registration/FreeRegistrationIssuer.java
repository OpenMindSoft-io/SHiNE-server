package server.archive.registration;

import sync.util.Base58Util;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Arrays;

/** Выдача (без публикации). Stage 8 публикует через Turbo и импортирует тот же raw DataItem. */
public final class FreeRegistrationIssuer {
    private final DataSource db;
    private final RegistrationCertificateSigner signer;
    private final boolean allowEmailReuse;

    public FreeRegistrationIssuer(DataSource db, RegistrarSigner signer) {
        this(db, signer, false);
    }

    public FreeRegistrationIssuer(DataSource db, RegistrarSigner signer, boolean allowEmailReuse) {
        this(db, new RegistrationCertificateSigner() {
            public byte[] publicKey32() { return signer.publicKey32(); }
            public byte[] issue(String login, byte[] root, byte[] blockchain, byte[] client, byte[] emailHash) {
                return FreeRegistrationCertificateV1.issueWithEmailHash(login, root, blockchain, client, emailHash, signer);
            }
        }, allowEmailReuse);
    }

    public FreeRegistrationIssuer(DataSource db, RegistrationCertificateSigner signer, boolean allowEmailReuse) {
        this.db = java.util.Objects.requireNonNull(db);
        this.signer = java.util.Objects.requireNonNull(signer);
        this.allowEmailReuse = allowEmailReuse;
    }

    /** Проверяет привязку локального ключа и сервера до открытия бесплатной регистрации. */
    static void validateConfiguredNamespace(DataSource db, RegistrarSigner signer, String namespace,
                                           String localServerLogin) throws Exception {
        if (!Arrays.equals(configuredNamespaceKey(db, namespace, localServerLogin), signer.publicKey32()))
            throw new IllegalStateException("Registrar public key does not match configured namespace");
    }

    static byte[] configuredNamespaceKey(DataSource db, String namespace, String localServerLogin) throws Exception {
        if (localServerLogin == null || localServerLogin.isBlank())
            throw new IllegalStateException("server.SHiNE.login is required for free registration");
        try (Connection conn = db.getConnection();
             PreparedStatement statement = conn.prepareStatement("""
                 SELECT namespace_type, registrar_pubkey, default_server_login
                 FROM shine_namespace_current WHERE namespace = ?
                 """)) {
            statement.setString(1, namespace);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next() || rs.getInt("namespace_type") != 2)
                    throw new IllegalStateException("Configured free registration namespace is unavailable");
                byte[] namespaceKey = Base58Util.decode(rs.getString("registrar_pubkey"));
                if (namespaceKey.length != 32) throw new IllegalStateException("Invalid namespace key");
                String namespaceServer = rs.getString("default_server_login");
                if (namespaceServer == null || !namespaceServer.equalsIgnoreCase(localServerLogin.trim()))
                    throw new IllegalStateException("Configured free namespace belongs to another access server");
                return namespaceKey;
            }
        }
    }

    /** Выдаётся только после успешной проверки challenge в FreeRegistrationWorkflow. */
    synchronized byte[] issue(String fullLogin, byte[] root32, byte[] blockchain32,
                              byte[] client32, String email) throws Exception {
        FreeRegistrationCertificateV1.validateLogin(fullLogin);
        String namespace = fullLogin.substring(fullLogin.indexOf('@') + 1);
        byte[] expectedEmail = FreeRegistrationCertificateV1.emailHash(email);
        try (Connection conn = db.getConnection()) {
            conn.setReadOnly(true);
            String sql = """
                SELECT namespace_type, min_localpart_len, registrar_pubkey, default_server_login
                FROM shine_namespace_current WHERE namespace = ?
                """;
            try (PreparedStatement statement = conn.prepareStatement(sql)) {
                statement.setString(1, namespace);
                try (ResultSet rs = statement.executeQuery()) {
                    if (!rs.next() || rs.getInt("namespace_type") != 2 ||
                          fullLogin.indexOf('@') < rs.getInt("min_localpart_len"))
                        throw new IllegalArgumentException("Free namespace is unavailable");
                    byte[] nsPub = Base58Util.decode(rs.getString("registrar_pubkey"));
                    if (!Arrays.equals(nsPub, signer.publicKey32()))
                        throw new IllegalStateException("Registrar public key does not match on-chain namespace");
                    String server = rs.getString("default_server_login");
                    if (server == null || server.isBlank())
                        throw new IllegalStateException("Free namespace server is not configured");
                }
            }
            try (PreparedStatement ps = conn.prepareStatement(
                "SELECT 1 FROM user_identity_current WHERE normalized_login = ?")) {
                ps.setString(1, fullLogin.toLowerCase(java.util.Locale.ROOT));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) throw new IllegalArgumentException("Login is already registered");
                }
            }
            if (!allowEmailReuse) {
                try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT 1 FROM free_registration_certificate WHERE email_sha256 = ?")) {
                    ps.setBytes(1, expectedEmail);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) throw new IllegalArgumentException("Email hash already registered");
                    }
                }
            }
        }
        // Это только подписанный артефакт, не активная регистрация. Перед Turbo
        // и локальным импортом обязательно повторять уникальность в транзакции БД.
        byte[] signed = signer.issue(fullLogin, root32, blockchain32, client32, expectedEmail);
        var verified = FreeRegistrationCertificateV1.verify(signed, signer.publicKey32());
        if (!fullLogin.equals(verified.login()) || !Arrays.equals(root32, verified.rootKey()) ||
                !Arrays.equals(blockchain32, verified.blockchainKey()) || !Arrays.equals(client32, verified.clientKey()) ||
                !Arrays.equals(expectedEmail, verified.emailSha256()))
            throw new IllegalStateException("Registrar returned mismatched certificate");
        return signed;
    }
}
