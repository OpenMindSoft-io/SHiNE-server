package server.publichtml;

import java.util.*;

record PublicRoute(String kind, String login, String section, int ordinal) {
    static final Map<String,String> RELATIONS = Map.of(
            "friends","Друзья", "close_friends","Близкие друзья",
            "primary_received","Полученные подтверждения", "primary_given","Выданные подтверждения",
            "shine_received","Полученные сияния", "shine_given","Выданные сияния");

    static boolean login(String s) { return s.matches("[A-Za-z0-9_]+@[A-Za-z0-9_]+"); }
    static boolean slug(String s) { return s.matches("[A-Za-z0-9_-]{1,32}") && !s.matches("[0-9]+"); }

    // null оставляет служебные и старые технические ссылки маршрутизатору SPA.
    static PublicRoute parse(String path) {
        if (path == null || path.length() > 512 || !path.startsWith("/")) return null;
        String[] parts = path.substring(1).split("/");
        if (parts.length == 0) return null;
        String kind = parts[0].toLowerCase(Locale.ROOT);
        int start = 1;
        String login = parts[0];
        if (login(login)) kind = "channel";
        else {
            if (parts.length < 2 || !login(parts[1])) return null;
            login = parts[1];
            start = 2;
        }
        int n = parts.length - start;
        String section = n > 0 ? parts[start] : "";
        switch (kind) {
            case "prof", "profile", "links":
                return n == 0 ? new PublicRoute(kind.equals("prof") ? "profile" : kind, login, "", 0) : null;
            case "list":
                if (n != 1) return null;
                if (section.equals("channels_owned") || section.equals("channels_following"))
                    return new PublicRoute("channels",login,section.substring(9),0);
                return RELATIONS.containsKey(section) ? new PublicRoute(kind,login,section,0) : null;
            case "channels":
                return n <= 1 && Set.of("","all","owned","following").contains(section)
                        ? new PublicRoute(kind,login,section,0) : null;
            case "about", "feed", "channel":
                if (n > 2 || kind.equals("about") && n > 1) return null;
                String name = "stories";
                if (n > 0 && slug(section)) { name = section; n--; }
                int number = 0;
                if (n == 1) {
                    String value = parts[parts.length-1];
                    if (kind.equals("about") || !value.matches("[1-9][0-9]{0,9}")) return null;
                    long parsed = Long.parseLong(value);
                    if (parsed > Integer.MAX_VALUE) return null;
                    number = (int)parsed;
                } else if (n != 0 || kind.equals("feed")) return null;
                return new PublicRoute(kind,login,name,number);
            default: return null;
        }
    }
}
