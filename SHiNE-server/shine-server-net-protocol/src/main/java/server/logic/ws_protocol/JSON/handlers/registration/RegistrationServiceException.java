package server.logic.ws_protocol.JSON.handlers.registration;

/** Ошибка внешнего регистратора, безопасная для публичного API. */
public final class RegistrationServiceException extends Exception {
    private final int status;
    public RegistrationServiceException(int status) { super("Registration signer unavailable: " + status); this.status=status; }
    public int status() { return status; }
}
