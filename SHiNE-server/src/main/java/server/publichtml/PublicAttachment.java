package server.publichtml;

import java.util.*;
import java.util.regex.Pattern;

final class PublicAttachment {
    private static final Pattern MARKER = Pattern.compile("^<(?:S:att|S:attach|SHiNE:attach);(v=[23];[^>\\n]{1,2048})>\\n?");
    static String render(String text,StringBuilder html) {
        for (int i=0;i<10;i++) {
            var match = MARKER.matcher(text);
            if (!match.find()) break;
            Map<String,String> values = new HashMap<>();
            for (String part : match.group(1).split(";")) {
                int eq = part.indexOf('=');
                if (eq>0) values.put(part.substring(0,eq),part.substring(eq+1));
            }
            String id = values.getOrDefault("ar","");
            if (!id.matches("[A-Za-z0-9_-]{43}")) break;
            String name = PublicPage.escape(values.getOrDefault("nm","Вложение"));
            String url = "https://arweave.net/"+id;
            html.append("<div><a rel='noreferrer' href='").append(url).append("'>");
            if (values.getOrDefault("mm","").matches("image/(png|jpeg|webp|gif|avif)"))
                html.append("<img loading=lazy referrerpolicy=no-referrer src='").append(url).append("' alt=\"").append(name).append("\">");
            else html.append(name);
            html.append("</a></div>");
            text = text.substring(match.end());
        }
        return text;
    }
}
