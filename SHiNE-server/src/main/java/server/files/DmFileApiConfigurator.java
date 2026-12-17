package server.files;

import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;

/** Регистрирует HTTP API content-addressed хранилища DM-файлов. */
public final class DmFileApiConfigurator {

    private DmFileApiConfigurator() {}

    public static void register(ServletContextHandler context) {
        context.addServlet(new ServletHolder(new DmFileServlet()), "/dm-files/*");
        context.addServlet(new ServletHolder(new R2DmPrepareServlet()), "/api/dm-files/prepare");
    }
}
