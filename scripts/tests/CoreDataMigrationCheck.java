package shine.db;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.lang.reflect.InvocationHandler;
import java.sql.*;
import java.util.*;
import utils.config.ServerEnvironment;

/** Offline JDBC control-flow check; NOT an execution of SQL on a real PostgreSQL server. */
public final class CoreDataMigrationCheck {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    private static final class Fake {
        int committedVersion, version, commitCount, rollbackCount, resetCount, auditCount;
        boolean autoCommit = true, certificate, failV53;
        final List<String> sql = new ArrayList<>();
        final Map<String,String> settings = new HashMap<>();

        Fake(int initial, boolean certificate) {
            version = committedVersion = initial;
            this.certificate = certificate;
        }

        ResultSet rows(Object[]... rows) {
            int[] at = {-1};
            return proxy(ResultSet.class, (p,m,a) -> switch (m.getName()) {
                case "next" -> ++at[0] < rows.length;
                case "getInt", "getString", "getBytes" -> rows[at[0]][((Integer)a[0])-1];
                case "close" -> null;
                default -> throw new AssertionError(m.getName());
            });
        }

        Statement statement(String prepared) {
            Map<Integer,String> args = new HashMap<>();
            Class<? extends Statement> type = prepared == null ? Statement.class : PreparedStatement.class;
            return proxy(type, (p,m,a) -> {
                switch (m.getName()) {
                    case "close": return null;
                    case "setString": args.put((Integer)a[0], (String)a[1]); return null;
                    case "executeBatch": return new int[0];
                    case "executeQuery": {
                        String query = (String)a[0];
                        if (query.contains("SELECT schema_version")) return rows(new Object[]{version});
                        if (query.contains("FROM free_registration_certificate"))
                            return certificate ? rows(new Object[]{"alice@free","id",new byte[]{1},new byte[]{2},new byte[]{3}}) : rows();
                        if (query.contains("FROM blockchain_state_store")) return rows();
                        throw new AssertionError(query);
                    }
                    case "execute": {
                        check(!autoCommit, "migration SQL outside transaction");
                        if (prepared != null) {
                            settings.put(args.get(1),args.get(2));
                            return false;
                        }
                        String query = (String)a[0];
                        sql.add(query);
                        String trimmed = query.trim().replaceAll("(?m)^--.*$", "").trim();
                        check(!trimmed.matches("(?is)^(BEGIN|COMMIT|ROLLBACK)\\s*;?$"), "SQL owns transaction");
                        if (query.startsWith("DELETE FROM blocks_store")) resetCount++;
                        if (query.contains("SET schema_version=52")) version = 52;
                        if (query.contains("SET schema_version=53")) {
                            if (failV53) throw new SQLException("simulated failure");
                            version = 53;
                        }
                        return false;
                    }
                    default: throw new AssertionError(m.getName());
                }
            });
        }

        Connection connection() {
            return proxy(Connection.class, (p,m,a) -> switch (m.getName()) {
                case "getAutoCommit" -> autoCommit;
                case "setAutoCommit" -> { autoCommit = (Boolean)a[0]; yield null; }
                case "commit" -> { commitCount++; committedVersion = version; yield null; }
                case "rollback" -> { rollbackCount++; version = committedVersion; yield null; }
                case "createStatement" -> statement(null);
                case "prepareStatement" -> statement((String)a[0]);
                default -> throw new AssertionError(m.getName());
            });
        }

        void migrate(boolean failAudit) throws Exception {
            var method = DatabaseInitializer.class.getDeclaredMethod("migrateCoreData",
                    Connection.class, DatabaseInitializer.RegistrationCertificateAudit.class);
            method.setAccessible(true);
            try {
                method.invoke(null, connection(), (DatabaseInitializer.RegistrationCertificateAudit)
                        (login, id, raw, email, signature) -> {
                            auditCount++;
                            check(resetCount == 0, "certificate audit ran after public reset");
                            check(login.equals("alice@free") && id.equals("id"), "certificate metadata");
                            if (failAudit) throw new IllegalArgumentException("simulated incompatible cert");
                        });
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof Exception ex) throw ex;
                throw e;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        boolean test = Boolean.parseBoolean(args[0]);
        check(ServerEnvironment.TEST_MODE == test, "environment");
        Fake success = new Fake(51, true);
        success.migrate(false);
        check(success.auditCount == 1 && success.resetCount == 1, "audit/reset");
        check(success.committedVersion == 53 && success.commitCount == 1 && success.rollbackCount == 0, "atomic success");
        check(success.settings.get("shine.legacy_namespace").equals(test ? "test5570" : "SHiNE"), "legacy namespace");
        check(success.settings.get("shine.protocol_namespace").equals(test ? "test5511" : "SHiNE"), "target namespace");
        check(success.settings.get("shine.allow_public_reset").equals("yes"), "one-time flag");
        check(success.settings.get("shine.certificates_verified").equals("yes"), "audit setting");
        check(success.sql.stream().noneMatch(q -> q.matches("(?is).*DELETE FROM (free_registration_certificate|user_identity_current|signed_messages|user_settings)\\b.*")), "private or identity deletion");
        Fake rejected = new Fake(51, true);
        try { rejected.migrate(true); throw new AssertionError("certificate should reject"); }
        catch (SQLException expected) { check(rejected.resetCount == 0 && rejected.rollbackCount == 1 && rejected.committedVersion == 51, "audit failure rollback"); }
        Fake failed = new Fake(51, false);
        failed.failV53 = true;
        try { failed.migrate(false); throw new AssertionError("v53 should fail"); }
        catch (SQLException expected) { check(failed.resetCount == 1 && failed.rollbackCount == 1 && failed.committedVersion == 51 && failed.commitCount == 0, "v53 failure rollback"); }
        Fake resume = new Fake(52, true);
        resume.migrate(false);
        check(resume.resetCount == 0 && resume.committedVersion == 53, "resume v52 without reset");
        Fake done = new Fake(53, true);
        done.migrate(false);
        check(done.resetCount == 0 && done.auditCount == 0 && done.committedVersion == 53, "v53 idempotence");
        System.out.println("Core/Data migration JDBC checks OK: " + (test ? "test" : "production"));
    }
}
