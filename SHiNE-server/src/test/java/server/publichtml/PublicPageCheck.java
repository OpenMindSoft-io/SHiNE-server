package server.publichtml;

import java.util.List;

public class PublicPageCheck {
    public static void main(String[] args) {
        for (String path : List.of("/manage/u@shine","/donate/u@shine","/block/a-001/23","/u@shine/0",
                "/u@shine/x/0","/list/u@shine/contacts","/profile/<script>","/u@shine/../2","/u@shine/1/1"))
            check(PublicRoute.parse(path)==null);
        for (String path : List.of("/u@shine","/profile/u@shine","/channels/u@shine/owned","/links/u@shine",
                "/about/u@shine","/list/u@shine/close_friends","/u@shine/111","/feed/u@shine/22"))
            check(PublicRoute.parse(path)!=null);
        var route = PublicRoute.parse("/u@shine/Journey/12");
        check(route.ordinal()==12 && route.section().equals("Journey"));
        check(PublicPage.error(503).document().contains("data-mode=\"home\""));
        String manual = new PublicPage(route,1,true).document();
        check(manual.contains("data-mode=\"manual\""));
        check(manual.contains("href=\"/login\"") && manual.contains("href=\"/register/welcome\""));
        check(new PublicPage(route,1,false).document().contains("SHiNE-autoStart"));
        check(PublicPage.escape("<a href=\"x\">&'").equals("&lt;a href=&quot;x&quot;&gt;&amp;&#39;"));
        var stats = new server.logic.ws_protocol.JSON.handlers.channels.PublicChannelReader.Stats(2,3,9,4,5,0,"678");
        var metrics = PublicPage.metrics(stats,"/SHiNE/u@shine/1?html=1#comments",1,true);
        check(metrics.matches(".*☀ 2.*♡ 3.*html=1#comments.*💬 4.*↻ 5.*⭐ 6[.]78.*"));
        var out = new StringBuilder();
        var body = PublicAttachment.render("<S:att;v=3;ar="+"a".repeat(43)+";nm=\"x;mm=image/png>\nbody",out);
        check(body.equals("body") && out.toString().contains("&quot;x"));
    }
    static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
