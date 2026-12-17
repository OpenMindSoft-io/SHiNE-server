package server.logic.ws_protocol.JSON.handlers.registration;

import java.util.Map;

/** SPI: HTTP/WS модуль не зависит от archive-модуля, устраняя циклический Gradle dependency. */
public final class RegistrationApiBridge {
    @FunctionalInterface public interface Service {
        Map<String, Object> execute(String operation, Net_Registration_Request request) throws Exception;
    }
    private static volatile Service service;
    private RegistrationApiBridge() {}
    public static void install(Service implementation) { service = java.util.Objects.requireNonNull(implementation); }
    public static void uninstall() { service = null; }
    public static Service get() { return service; }
}
