package server.archive.registration;

/** Выдаёт только полный регистрационный сертификат, не произвольную подпись. */
public interface RegistrationCertificateSigner {
    byte[] publicKey32();
    byte[] issue(String login, byte[] root, byte[] blockchain, byte[] client, byte[] emailHash) throws Exception;
}
