package server.archive.registration;

/** Отправка кода. Детали внешнего почтового провайдера не влияют на протокол регистрации. */
@FunctionalInterface
public interface RegistrationEmailSender {
    void sendVerificationCode(String recipient, String code) throws Exception;
}
