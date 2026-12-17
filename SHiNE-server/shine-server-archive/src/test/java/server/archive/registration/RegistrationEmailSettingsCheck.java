package server.archive.registration;

/** Offline проверка часового TTL на уровне UX отдельно; bypass должен быть строго opt-in. */
public final class RegistrationEmailSettingsCheck {
    public static void main(String[] args) {
        byte[] digest = RegistrationEmailCode.hash("challenge", "123456");
        var safe = new FreeRegistrationWorkflow(null, null, null, false);
        var test = new FreeRegistrationWorkflow(null, null, null, true);
        if (safe.isValidVerificationCode(digest, "challenge", "777777"))
            throw new AssertionError("Cheat unexpectedly enabled by default");
        if (!test.isValidVerificationCode(digest, "challenge", "777777"))
            throw new AssertionError("Explicit test code not accepted");
        if (!safe.isValidVerificationCode(digest, "challenge", "123456"))
            throw new AssertionError("Real code rejected");
        if (test.isValidVerificationCode(digest, "challenge", "1111"))
            throw new AssertionError("Old demo code unexpectedly accepted");
        if (test.isValidVerificationCode(digest, "challenge", "777778"))
            throw new AssertionError("Invalid code unexpectedly accepted");
        System.out.println("PASS: real code and opt-in test code");
    }
}
