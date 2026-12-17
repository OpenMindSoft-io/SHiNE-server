package sync.codec;

import sync.util.SolanaPdaUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Properties;

/** Отдельная offline-проверка, без RPC/DB; запуск через main(). */
public final class NamespaceV2VectorCheck {
    public static void main(String[] args) throws Exception {
        Properties p = new Properties();
        try (var stream = Files.newInputStream(Path.of(args[0]))) { p.load(stream); }
        String program = p.getProperty("program_id");
        if (!p.getProperty("namespace_free_pda").equals(SolanaPdaUtil.findNamespacePda("free", program)))
            throw new AssertionError("Namespace seed/PDA mismatch");
        if (!p.getProperty("user_bob_free_pda").equals(SolanaPdaUtil.findUserPdaV2("bob@free", program)))
            throw new AssertionError("User v2 seed/PDA mismatch");
        byte[] raw = HexFormat.of().parseHex(p.getProperty("namespace_free_bytes_hex"));
        var ns = ShineUsersCodec.parseNamespaceAccount(p.getProperty("namespace_free_pda"),
                42, Base64.getEncoder().encodeToString(raw), "test-signature", program);
        if (!"free".equals(ns.namespace()) || ns.type() != 2 ||
            ns.registrationFeeLamports().longValueExact() != 5_000_000L ||
            !"registrar@shine".equals(ns.defaultServerLogin()))
            throw new AssertionError("Namespace value mismatch");
        int currencyOffset = 5 + (raw[4] & 0xFF) + 8;
        byte[] version11 = new byte[raw.length+1];
        System.arraycopy(raw,0,version11,0,currencyOffset);
        version11[1] = 1;
        version11[currencyOffset] = 1;
        System.arraycopy(raw,currencyOffset,version11,currencyOffset+1,raw.length-currencyOffset);
        var upgraded = ShineUsersCodec.parseNamespaceAccount(p.getProperty("namespace_free_pda"),
                43, Base64.getEncoder().encodeToString(version11), "update", program);
        if (upgraded.currencyCode()!=1 || upgraded.registrationFeeLamports().longValueExact()!=5_000_000L)
            throw new AssertionError("Namespace 1.1 decode mismatch");
        version11[currencyOffset] = 2;
        try {
            ShineUsersCodec.parseNamespaceAccount(p.getProperty("namespace_free_pda"),
                    44, Base64.getEncoder().encodeToString(version11), "update", program);
            throw new AssertionError("Reserved currency 2 accepted");
        } catch (IllegalArgumentException expected) { }
        byte[] corrupt = raw.clone(); corrupt[6] ^= 1;
        try {
            ShineUsersCodec.parseNamespaceAccount(p.getProperty("namespace_free_pda"),
                42, Base64.getEncoder().encodeToString(corrupt), "test-signature", program);
            throw new AssertionError("Wrong PDA accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("PASS: Java namespace decoder & SHA256 PDA test vectors");
    }
}
