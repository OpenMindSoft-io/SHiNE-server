package server.archive.registration;

/** Интерфейс приватного регистратора: private key не передаётся в бизнес-логику. */
public interface RegistrarSigner extends AutoCloseable {
    byte[] publicKey32();
    byte[] sign(byte[] message);
    @Override default void close() {}
}
