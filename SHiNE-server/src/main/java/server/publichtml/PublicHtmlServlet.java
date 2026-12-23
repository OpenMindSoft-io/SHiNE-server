package server.publichtml;

import jakarta.servlet.http.*;
import java.io.IOException;
import java.sql.*;
import org.slf4j.LoggerFactory;
import shine.db.DbController;

public final class PublicHtmlServlet extends HttpServlet {
    private final boolean enabled;
    public PublicHtmlServlet(boolean enabled) { this.enabled = enabled; }

    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        var route = PublicRoute.parse(request.getPathInfo());
        if (!enabled || route == null) {
            response.setStatus(204); // Caddy подставляет index.html для маршрутов SPA.
            return;
        }
        response.setContentType("text/html;charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        String page = request.getParameter("page");
        boolean html = "1".equals(request.getParameter("html"));
        PublicPage result;
        if (page != null && !page.matches("[1-9][0-9]{0,6}")) result = PublicPage.error(404);
        else try (Connection c = DbController.getInstance().getConnection()) {
            c.setReadOnly(true);
            c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            c.setAutoCommit(false);
            try {
                result = new PublicPage(route, page == null ? 1 : Integer.parseInt(page), html).load(c);
            } finally { c.rollback(); }
        } catch (SQLException | RuntimeException e) {
            LoggerFactory.getLogger(getClass()).warn("Ошибка чтения публичной страницы", e);
            result = PublicPage.error(503);
        }
        response.setStatus(result.status);
        if (result.status == 503) response.setHeader("Retry-After", "60");
        response.getWriter().write(result.document());
    }
}
