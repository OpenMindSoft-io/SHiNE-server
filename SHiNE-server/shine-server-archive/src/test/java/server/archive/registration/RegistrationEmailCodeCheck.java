package server.archive.registration;

/** Локальная проверка генератора и сверки кода без БД/HTTP. */
public final class RegistrationEmailCodeCheck {
    public static void main(String[] args) {
        for (int i=0; i<1000; ++i) {
            String code = RegistrationEmailCode.generate();
            if (!code.matches("[0-9]{6}")) throw new AssertionError("Wrong length");
            byte[] hash = RegistrationEmailCode.hash("challenge-id", code);
            if (!RegistrationEmailCode.matches(hash, "challenge-id", code)) throw new AssertionError("Cannot verify");
            if (RegistrationEmailCode.matches(hash, "another-challenge", code)) throw new AssertionError("Challenge replay");
            if (RegistrationEmailCode.matches(hash, "challenge-id", "1111")) throw new AssertionError("Old demo code accepted");
            if (RegistrationEmailCode.matches(hash, "challenge-id", "bad")) throw new AssertionError("Bad code accepted");
        }
        System.out.println("PASS: email code generation and challenge binding");
    }
}
