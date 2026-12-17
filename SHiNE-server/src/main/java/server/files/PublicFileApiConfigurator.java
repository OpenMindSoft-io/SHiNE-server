package server.files;

import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;

/** Регистрирует HTTP API публичного content-addressed хранилища. */
public final class PublicFileApiConfigurator {

    private PublicFileApiConfigurator() {}

    public static void register(ServletContextHandler context) {
        context.addServlet(new ServletHolder(new UserFileServerServlet()), "/api/files/user-server");
    }
}
