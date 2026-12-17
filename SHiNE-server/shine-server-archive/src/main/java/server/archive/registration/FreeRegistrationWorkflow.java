package server.archive.registration;

import shine.db.DbController;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Внутренний state machine публичных операций регистрации. */
public final class FreeRegistrationWorkflow {
    public record NamespaceInfo(String namespace, int type, int minLoginLength, String priceLamports, int currencyCode, String serverLogin) {}
    public record Availability(boolean nameFree, boolean emailHashFree) {}
    public record LoginCheck(boolean loginAvailable, int namespaceType, int minLocalLength, String registrationFeeLamports, int currencyCode) {}
    public record EmailCheck(boolean emailAvailable, String emailStatus) {}
    public record Started(String challengeId, long expiresAtMs) {}
    public record Completed(String fullLogin, String dataItemId, String state, boolean alreadyImported) {}
    public record State(String status, String dataItemId, String publicationStatus, String innerSignature64B64,
                        String rootPublicKey, String blockchainPublicKey, String clientPublicKey,
                        String defaultServerLogin) {}

    private record Draft(String login, byte[] root, byte[] blockchain, byte[] client, String email,
                         long expiresAtMs, byte[] codeHash, int attempts, boolean delivered,
                         boolean verified, byte[] signedBytes) {
        Draft update(int attempts, boolean delivered, boolean verified, byte[] signedBytes) {
            return new Draft(login, root, blockchain, client, email, expiresAtMs,
                    codeHash, attempts, delivered, verified, signedBytes);
        }
    }
    private final Map<String, Draft> pending = new ConcurrentHashMap<>();
    // Не храним в БД почтовые адреса, пока регистрация не завершилась.
    private final Map<String, Long> recentEmails = new HashMap<>();
    private final Map<String, Long> recentLogins = new HashMap<>();
    private final java.util.ArrayDeque<Long> globalSendTimes = new java.util.ArrayDeque<>();
    private static final long TTL_MS = Duration.ofHours(1).toMillis();
    private static final long EMAIL_COOLDOWN_MS = Duration.ofMinutes(1).toMillis();
    private static final long GLOBAL_WINDOW_MS = Duration.ofHours(1).toMillis();
    private static final int MAX_EMAILS_PER_HOUR = 60;
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_PENDING = 512;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final FreeRegistrationIssuer issuer;
    private final FreeRegistrationPublisher publisher;
    private final RegistrationEmailSender emailSender;
    private final boolean allowTestCode;
    private final boolean allowEmailReuse;
    private final AllowedEmailDomains allowedEmailDomains;
    /** Единственный type-2 namespace, для которого этот сервер является регистратором. */
    private final String freeRegistrationNamespace;

    public FreeRegistrationWorkflow(FreeRegistrationIssuer issuer, FreeRegistrationPublisher publisher,
                                    RegistrationEmailSender emailSender, boolean allowTestCode, boolean allowEmailReuse,
                                    AllowedEmailDomains allowedEmailDomains, String freeRegistrationNamespace) {
        if ((issuer == null) != (publisher == null)) throw new IllegalArgumentException("Signer/publisher mismatch");
        if (issuer != null && emailSender == null) throw new IllegalArgumentException("Email sender is required");
        if (emailSender != null && allowedEmailDomains == null)
            throw new IllegalArgumentException("Allowed email domain list is required");
        this.allowedEmailDomains = allowedEmailDomains;
        this.issuer = issuer;
        this.publisher = publisher;
        this.emailSender = emailSender;
        this.allowTestCode = allowTestCode;
        this.allowEmailReuse = allowEmailReuse;
        this.freeRegistrationNamespace = normalizeConfiguredNamespace(freeRegistrationNamespace);
    }
    public FreeRegistrationWorkflow(FreeRegistrationIssuer issuer, FreeRegistrationPublisher publisher,
                                    RegistrationEmailSender emailSender, boolean allowTestCode, boolean allowEmailReuse,
                                    AllowedEmailDomains allowedEmailDomains) {
        this(issuer, publisher, emailSender, allowTestCode, allowEmailReuse, allowedEmailDomains, "");
    }
    private static String normalizeConfiguredNamespace(String value) {
        String namespace = value == null ? "" : value.trim();
        if (namespace.isEmpty()) return "";
        if (!namespace.matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Free registration namespace must use lowercase ASCII letters, digits or _");
        return namespace;
    }
    public FreeRegistrationWorkflow(FreeRegistrationIssuer issuer, FreeRegistrationPublisher publisher,
                                    RegistrationEmailSender emailSender, boolean allowTestCode, boolean allowEmailReuse) {
        this(issuer, publisher, emailSender, allowTestCode, allowEmailReuse,
                emailSender == null ? null : loadDefaultEmailDomains(), "");
    }
    private static AllowedEmailDomains loadDefaultEmailDomains() {
        try {
            return AllowedEmailDomains.load(java.nio.file.Path.of("allowed-email-domains.txt"));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot load allowed email domains", e);
        }
    }
    public FreeRegistrationWorkflow(FreeRegistrationIssuer issuer, FreeRegistrationPublisher publisher,
                                    RegistrationEmailSender emailSender, boolean allowTestCode) {
        this(issuer, publisher, emailSender, allowTestCode, false);
    }
    public FreeRegistrationWorkflow(FreeRegistrationIssuer issuer, FreeRegistrationPublisher publisher,
                                    RegistrationEmailSender emailSender) {
        this(issuer, publisher, emailSender, false);
    }
    public FreeRegistrationWorkflow(FreeRegistrationIssuer issuer, FreeRegistrationPublisher publisher) {
        this(issuer, publisher, null);
    }
    public List<NamespaceInfo> listNamespaces() throws Exception {
        List<NamespaceInfo> result = new ArrayList<>();
        try (Connection c = DbController.getInstance().getConnection();
             PreparedStatement ps = c.prepareStatement("""
                 SELECT namespace,namespace_type,min_localpart_len,registration_fee_lamports,currency_code,default_server_login
                 FROM shine_namespace_current
                 WHERE namespace_type = 1 OR (namespace_type = 2 AND namespace = ?)
                 ORDER BY namespace
                 """)) {
            ps.setString(1, freeRegistrationNamespace);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) result.add(new NamespaceInfo(rs.getString(1),rs.getInt(2),rs.getInt(3),
                        rs.getString(4),rs.getInt(5),rs.getString(6)));
            }
        }
        return List.copyOf(result);
    }
    public LoginCheck checkLogin(String login) throws Exception {
        FreeRegistrationCertificateV1.validateLogin(login);
        String namespace=login.substring(login.indexOf('@')+1);
        try (Connection c=DbController.getInstance().getConnection()) {
            int type, minimum, currencyCode; String fee;
            try (PreparedStatement p=c.prepareStatement("SELECT namespace_type,min_localpart_len,registration_fee_lamports,currency_code FROM shine_namespace_current WHERE namespace=?")) {
                p.setString(1,namespace);
                try (ResultSet rs=p.executeQuery()) {
                    if (!rs.next()) throw new IllegalArgumentException("Namespace is unavailable");
                    type=rs.getInt(1); minimum=rs.getInt(2); fee=rs.getString(3); currencyCode=rs.getInt(4);
                    if (type == 2 && !namespace.equals(freeRegistrationNamespace))
                        throw new IllegalArgumentException("Free registration is unavailable for this namespace");
                    if (currencyCode != 1) throw new IllegalStateException("Unsupported namespace currency");
                    if (login.indexOf('@') < minimum) throw new IllegalArgumentException("Login shorter than namespace minimum");
                }
            }
            try (PreparedStatement p=c.prepareStatement("SELECT 1 FROM user_identity_current WHERE normalized_login=?")) {
                p.setString(1, login.toLowerCase(java.util.Locale.ROOT));
                try (ResultSet rs=p.executeQuery()) { return new LoginCheck(!rs.next(),type,minimum,fee,currencyCode); }
            }
        }
    }
    public EmailCheck checkEmail(String email) throws Exception {
        // До запроса к БД: отсутствие разрешения не должно раскрывать занятость email.
        String normalizedEmail = FreeRegistrationCertificateV1.normalizeEmail(email);
        if (allowedEmailDomains == null || !allowedEmailDomains.permits(normalizedEmail))
            return new EmailCheck(false, "DOMAIN_NOT_ALLOWED");
        byte[] hash=FreeRegistrationCertificateV1.emailHash(normalizedEmail);
        if (allowEmailReuse) return new EmailCheck(true, "AVAILABLE");
        try (Connection c=DbController.getInstance().getConnection();
             PreparedStatement p=c.prepareStatement("SELECT 1 FROM free_registration_certificate WHERE email_sha256=?")) {
            p.setBytes(1,hash);
            try(ResultSet rs=p.executeQuery()) { return rs.next() ? new EmailCheck(false, "ALREADY_REGISTERED")
                                      : new EmailCheck(true, "AVAILABLE"); }
        }
    }
    /** Устаревший внутренний helper: внешний API использует две отдельные операции. */
    public Availability availability(String login,String email) throws Exception {
        return new Availability(checkLogin(login).loginAvailable(),checkEmail(email).emailAvailable());
    }
    public Started start(String login, byte[] root, byte[] blockchain, byte[] client, String email) throws Exception {
        if (issuer == null || publisher == null || emailSender == null)
            throw new IllegalStateException("Free registration is disabled");
        FreeRegistrationCertificateV1.identityFields(login,root,blockchain,client);
        LoginCheck checked = checkLogin(login);
        if (checked.namespaceType()!=2 || !checked.loginAvailable())
            throw new IllegalStateException("Login is unavailable");
        if (!checkEmail(email).emailAvailable()) throw new IllegalStateException("Email is unavailable");
        String cleanEmail=FreeRegistrationCertificateV1.normalizeEmail(email);
        String normalizedLogin=login.toLowerCase(java.util.Locale.ROOT);
        byte[] id=new byte[32]; RANDOM.nextBytes(id);
        String challenge=Base64.getUrlEncoder().withoutPadding().encodeToString(id);
        String code=RegistrationEmailCode.generate();
        long now=System.currentTimeMillis();
        long expires=now+TTL_MS;
        Draft draft=new Draft(login,root.clone(),blockchain.clone(),client.clone(),cleanEmail,
                expires,RegistrationEmailCode.hash(challenge,code),0,false,false,null);
        synchronized (this) {
            pending.entrySet().removeIf(e->e.getValue().expiresAtMs < now);
            recentEmails.entrySet().removeIf(e->e.getValue() < now-TTL_MS);
            recentLogins.entrySet().removeIf(e->e.getValue() < now-TTL_MS);
            while(!globalSendTimes.isEmpty() && globalSendTimes.peekFirst() < now-GLOBAL_WINDOW_MS)
                globalSendTimes.removeFirst();
            if (pending.size() >= MAX_PENDING) throw new IllegalStateException("Too many pending registrations");
            if (now-recentEmails.getOrDefault(cleanEmail,0L) < EMAIL_COOLDOWN_MS ||
                now-recentLogins.getOrDefault(normalizedLogin,0L) < EMAIL_COOLDOWN_MS)
                throw new IllegalStateException("Please wait before requesting another code");
            if (globalSendTimes.size() >= MAX_EMAILS_PER_HOUR)
                throw new IllegalStateException("Email verification temporarily limited");
            recentEmails.put(cleanEmail,now);
            recentLogins.put(normalizedLogin,now);
            globalSendTimes.addLast(now);
            pending.put(challenge,draft);
        }
        try {
            // Не блокируем monitor workflow на время HTTP-запроса к Resend.
            emailSender.sendVerificationCode(cleanEmail,code);
        } catch (Exception e) {
            synchronized (this) {
                pending.remove(challenge);
                recentEmails.remove(cleanEmail,now);
                recentLogins.remove(normalizedLogin,now);
                globalSendTimes.removeFirstOccurrence(now);
            }
            throw e;
        }
        synchronized (this) {
            // Новый успешно отправленный код заменяет старые заявки на тот же login/email.
            pending.entrySet().removeIf(e -> !e.getKey().equals(challenge) &&
                    (e.getValue().email.equals(cleanEmail) ||
                     e.getValue().login.equalsIgnoreCase(login)));
            pending.computeIfPresent(challenge,(key,d)->d.update(d.attempts,true,d.verified,d.signedBytes));
        }
        return new Started(challenge,expires);
    }
    boolean isValidVerificationCode(byte[] expectedHash, String challenge, String code) {
        return (allowTestCode && "777777".equals(code))
                || RegistrationEmailCode.matches(expectedHash, challenge, code);
    }

    public synchronized Completed confirm(String challenge, String code) throws Exception {
        if (publisher == null) throw new IllegalStateException("Free registration disabled");
        if (challenge == null || challenge.isBlank())
            throw new IllegalArgumentException("Registration challenge missing");
        Draft d=pending.get(challenge);
        if (d==null || d.expiresAtMs < System.currentTimeMillis()) {
            pending.remove(challenge); throw new IllegalArgumentException("Registration challenge missing or expired");
        }
        if (!d.delivered) throw new IllegalStateException("Verification email is not delivered yet");
        if (!d.verified) {
            if (!isValidVerificationCode(d.codeHash, challenge, code)) {
                if (d.attempts+1 >= MAX_ATTEMPTS) pending.remove(challenge);
                else pending.put(challenge,d.update(d.attempts+1,true,false,d.signedBytes));
                throw new IllegalArgumentException("Invalid email code");
            }
            // Если Turbo не ответит, подтверждённая заявка может быть повторена до TTL.
            d=d.update(d.attempts,true,true,d.signedBytes);
            pending.put(challenge,d);
        }
        byte[] signed=d.signedBytes;
        if(signed==null) {
            signed=issuer.issue(d.login,d.root,d.blockchain,d.client,d.email);
            d=d.update(d.attempts,true,true,signed);
            pending.put(challenge,d);
        }
        VerifiedFreeRegistrationImporter.ImportResult result=publisher.publishSigned(signed);
        // Повтор использует тот же подписанный DataItem, без смены ключей и адреса email.
        return new Completed(result.login(),result.dataItemId(),"TURBO_ACCEPTED",result.alreadyImported());
    }
    public State getStatus(String login) throws Exception {
        FreeRegistrationCertificateV1.validateLogin(login);
        try (Connection c=DbController.getInstance().getConnection();
             PreparedStatement p=c.prepareStatement("""
                 SELECT i.registration_status,i.free_data_item_id,f.publication_status,f.inner_signature,
                        i.root_key,i.blockchain_key,i.client_key,n.default_server_login
                 FROM user_identity_current i
                 LEFT JOIN free_registration_certificate f ON f.data_item_id=i.free_data_item_id
                 LEFT JOIN shine_namespace_current n ON n.namespace=i.namespace
                 WHERE i.normalized_login=?
                 """)) {
            p.setString(1,login.toLowerCase(java.util.Locale.ROOT));
            try (ResultSet r=p.executeQuery()) {
                return r.next()?new State(r.getString(1),r.getString(2),r.getString(3),
                    r.getBytes(4)==null?null:Base64.getEncoder().encodeToString(r.getBytes(4)),
                    r.getString(5),r.getString(6),r.getString(7),r.getString(8))
                    :new State("NOT_FOUND",null,null,null,null,null,null,null);
            }
        }
    }
}
