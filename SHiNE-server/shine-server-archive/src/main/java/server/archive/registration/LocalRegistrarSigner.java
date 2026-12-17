package server.archive.registration;

import utils.crypto.Ed25519Util;
import utils.config.AppConfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;

/** Временный signer. Файл вне Git: одно значение Base64 от 32-байтного Ed25519 seed. */
public final class LocalRegistrarSigner implements RegistrarSigner {
    private final byte[] seed32;
    private final byte[] publicKey32;
    private boolean closed;

    public LocalRegistrarSigner(byte[] seed) {
        if (seed == null || seed.length != 32) throw new IllegalArgumentException("Registrar seed must be 32 bytes");
        this.seed32 = seed.clone();
        this.publicKey32 = Ed25519Util.derivePublicKey(seed32);
    }

    public static LocalRegistrarSigner fromConfig(AppConfig config) throws Exception {
        if (!config.getBoolean("freeRegistration.enabled", false))
            throw new IllegalStateException("Free registration is disabled");
        String path = config.getStringOrEmpty("freeRegistration.registrarSeedFile");
        if (path.isEmpty()) throw new IllegalStateException("Registrar key path is not configured");
        byte[] seed = Base64.getDecoder().decode(Files.readString(Path.of(path), StandardCharsets.UTF_8).trim());
        try { return new LocalRegistrarSigner(seed); }
        finally { Arrays.fill(seed, (byte) 0); }
    }

    @Override public synchronized byte[] publicKey32() { return publicKey32.clone(); }
    @Override public synchronized byte[] sign(byte[] message) {
        if (closed) throw new IllegalStateException("Signer closed");
        return Ed25519Util.sign(message, seed32);
    }
    @Override public synchronized void close() {
        Arrays.fill(seed32, (byte) 0);
        closed = true;
    }
}
