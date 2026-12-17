package server.files;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import shine.db.dao.UserAccessServersCurrentDAO;
import shine.db.entities.UserAccessServerRouteEntry;

import java.io.IOException;
import java.util.regex.Pattern;

/** Публичный resolver файловых доменов на основе синхронизированной PostgreSQL-проекции Solana. */
public final class UserFileServerServlet extends HttpServlet {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern LOGIN = Pattern.compile("^[a-zA-Z0-9_.-]{1,64}@[a-zA-Z0-9_.-]{1,128}$");

    @Override protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Access-Control-Allow-Origin", "*");
        response.setHeader("Cache-Control", "no-store");
        String login = String.valueOf(request.getParameter("login")).trim();
        if (!LOGIN.matcher(login).matches()) {
            reply(response, 400, "Invalid login", null); return;
        }
        try {
            UserAccessServerRouteEntry route = UserAccessServersCurrentDAO.getInstance().findPrimaryByUserLogin(login);
            if (route == null || route.getServerLogin() == null || route.getServerUrl() == null) {
                reply(response, 404, "User access server not found in synchronized data", null); return;
            }
            reply(response, 200, null, route);
        } catch (Exception error) {
            getServletContext().log("User file server lookup failed", error);
            reply(response, 503, "Server directory temporarily unavailable", null);
        }
    }

    private static void reply(HttpServletResponse response, int status, String error,
                              UserAccessServerRouteEntry route) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        if (error != null) body.put("error", error);
        else {
            body.put("serverLogin", route.getServerLogin());
            body.put("serverUrl", route.getServerUrl());
        }
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        JSON.writeValue(response.getOutputStream(), body);
    }
}
