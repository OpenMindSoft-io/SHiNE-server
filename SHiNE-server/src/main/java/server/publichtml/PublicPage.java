package server.publichtml;

import server.logic.ws_protocol.JSON.handlers.channels.PublicChannelReader;
import server.logic.ws_protocol.JSON.handlers.profile.AvatarValueParser;
import shine.db.dao.*;
import java.sql.*;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.math.BigDecimal;
import java.util.*;

final class PublicPage {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm 'UTC'", Locale.forLanguageTag("ru")).withZone(ZoneOffset.UTC);
    private static final int SIZE = 20;
    private static final String BASE = "/SHiNE/";
    private final PublicRoute route;
    private final int page, offset;
    private final boolean html;
    private final StringBuilder content = new StringBuilder();
    private final UserProfileStateDAO profiles = UserProfileStateDAO.getInstance();
    private String login, title, path, description = "";
    private boolean profile;
    private String sidebar = "";
    int status = 200;

    PublicPage(PublicRoute route, int page, boolean html) {
        this.route = route;
        this.page = page;
        this.offset = (page - 1) * SIZE;
        this.html = html;
    }

    static PublicPage error(int status) {
        var p = new PublicPage(null, 1, true);
        p.status = status;
        p.title = switch (status) {
            case 410 -> "Материал удалён";
            case 503 -> "Данные временно недоступны. Попробуйте позже.";
            default -> "Страница не найдена";
        };
        return p;
    }

    PublicPage load(Connection c) throws SQLException {
        String chain;
        try (var ps = c.prepareStatement("SELECT login,blockchain_name FROM user_identity_current WHERE lower(login)=lower(?) LIMIT 1")) {
            ps.setString(1, route.login());
            try (var rs = ps.executeQuery()) {
                if (!rs.next()) return error(404);
                login = rs.getString(1);
                chain = rs.getString(2);
            }
        }
        if (chain == null || chain.isBlank() || CanonicalChainResolver.getInstance().getHash(c, chain, 0) == null)
            return error(503);
        path = BASE + route.kind() + "/" + login;
        boolean feed = route.kind().equals("channel") || route.kind().equals("feed");
        profile = !feed && !route.kind().equals("about");
        if (profile) profileHeader(profiles.get(c, login));
        switch (route.kind()) {
            case "profile" -> {
                var card = profiles.get(c, login);
                title = (card.firstName()+" "+card.lastName()).trim();
                if (title.isBlank()) title = login;
                content.append("<h2>О себе</h2>");
                for (String key : List.of("about","spiritual_path")) {
                    var value = UserParamsDAO.getInstance().getByLoginAndParam(c, login, key);
                    if (value != null && !value.getValue().isBlank()) {
                        if (!key.equals("about")) content.append("<h2>Духовный путь</h2>");
                        paragraph(value.getValue());
                    } else if (key.equals("about")) content.append("<p class=empty>Не заполнено</p>");
                }
            }
            case "links" -> {
                title = "Связи · " + login;
                boolean any = false;
                for (String key : List.of("close_friends","family","friends")) {
                    var people = key.equals("family") ? relatives(c)
                            : profiles.listRelations(c,login,key,SIZE+1,offset).stream()
                            .map(r -> new Person(r.login(),r.firstName(),r.lastName(),r.avatarAr())).toList();
                    if (people.isEmpty()) continue;
                    any = true;
                    content.append("<h2>").append(key.equals("family") ? "Родственники" : PublicRoute.RELATIONS.get(key))
                            .append("</h2><ul class=people>");
                    for (var person : people.stream().limit(SIZE).toList()) {
                        String name = (person.first()+" "+person.last()).trim();
                        content.append("<li><a href='").append(escape(BASE+"links/"+person.login()+suffix())).append("'>")
                                .append(portrait(person.login(),person.avatar()))
                                .append(escape(name.isBlank()?person.login():name)).append("</a></li>");
                    }
                    content.append("</ul>");
                    if (people.size()>SIZE) link(path+"?page="+(page+1),"Далее →");
                }
                if (!any) paragraph("Нет публичных связей.");
                if (page>1) link(path+"?page="+(page-1),"← Назад");
            }
            case "list" -> {
                title = PublicRoute.RELATIONS.get(route.section())+" · "+login;
                path += "/" + route.section();
                var people = profiles.listRelations(c,login,route.section(),SIZE+1,offset);
                for (var person : people.stream().limit(SIZE).toList())
                    row(BASE+"links/"+person.login(), person.firstName()+" "+person.lastName()+" · "+person.login());
                pagination(people.size()>SIZE);
            }
            case "channels" -> {
                boolean following = route.section().equals("following");
                String mode = following ? "following" : "owned";
                title = (following ? "Подписки" : "Каналы")+" · "+login;
                path += "/"+mode;
                var channels = profiles.listPublicChannels(c,login,mode,false,SIZE+1,offset);
                for (var item : channels.stream().limit(SIZE).toList()) {
                    if (item.deleted() || !PublicRoute.login(item.ownerLogin()) || !PublicRoute.slug(item.slug())) continue;
                    String url = channelPath(item.ownerLogin(),item.slug());
                    content.append("<a class=channel href='").append(escape(url+suffix())).append("'>")
                            .append(portrait(item.slug(),item.avatarAr())).append("<span>").append(escape(item.displayName()))
                            .append("<small>").append(escape(url.substring(BASE.length()))).append("</small></span></a>");
                }
                if (channels.isEmpty()) paragraph(following?"Нет публичных подписок.":"Нет публичных каналов.");
                pagination(channels.size()>SIZE);
            }
            default -> {
                boolean about = route.kind().equals("about");
                var channel = PublicChannelReader.read(c,login,chain,route.section(),route.ordinal(),offset,SIZE,about);
                if (channel.status()!=200) return error(channel.status());
                String base = channelPath(login,route.section());
                title = channel.title();
                if (about) avatar(channel.avatar());
                if (about) {
                    path = BASE+"about/"+base.substring(BASE.length());
                    row(base,"Публикации");
                    paragraph(channel.description());
                    return this;
                }
                var owner = profiles.get(c, login);
                sidebar = channelCard(channel, owner, base);
                content.append("<div class=totals><span>Подписчики · ").append(channel.subscribers())
                        .append("</span><span>Публикации · ").append(channel.total()).append("</span></div>");
                path = base;
                if (route.ordinal()>0) {
                    path += "/"+route.ordinal();
                    title += " · №"+route.ordinal();
                    row(base,"Все публикации");
                } else if (channel.description()!=null) description = channel.description();
                for (var post : channel.posts()) article(post,base,owner);
                if (route.ordinal()>0) {
                    if (route.ordinal()>1) link(base+"/"+(route.ordinal()-1),"← Предыдущая");
                    if (route.ordinal()<channel.total()) link(base+"/"+(route.ordinal()+1),"Следующая →");
                    content.append("<h2 id=comments>Комментарии</h2>");
                    for (var reply : channel.replies().stream().limit(SIZE).toList()) article(reply,base,owner);
                    pagination(channel.replies().size()>SIZE);
                } else pagination(channel.total()>offset+SIZE);
            }
        }
        return this;
    }

    private String suffix() { return html ? "?html=1" : ""; }

    private static String portrait(String user,String raw) {
        String id = raw!=null && raw.matches("[a-zA-Z0-9_-]{43}") ? raw : AvatarValueParser.parse(raw).ar();
        return id.isEmpty() ? "<span class=portrait>"+escape(user.substring(0,user.offsetByCodePoints(0,1)).toUpperCase(Locale.ROOT))+"</span>"
                : "<img class=portrait alt='' src='https://arweave.net/"+id+"'>";
    }

    private void profileHeader(UserProfileStateDAO.ProfileCard card) {
        String name = (card.firstName()+" "+card.lastName()).trim();
        content.append("<div class=hero>").append(portrait(login,card.avatarAr()))
                .append("<h1>").append(escape(name.isBlank()?login:name)).append("<small>").append(escape(login))
                .append("</small></h1></div><nav>");
        String active = switch (route.kind()) {
            case "list" -> "links";
            case "channels" -> route.section().equals("following")?"following":"owned";
            default -> route.kind();
        };
        tab("profile","Профиль","profile/"+login,active);
        tab("owned","Каналы","channels/"+login+"/owned",active);
        tab("following","Подписки","channels/"+login+"/following",active);
        tab("links","Связи","links/"+login,active);
        content.append("</nav>");
    }

    private void tab(String id,String label,String url,String active) {
        content.append("<a ").append(id.equals(active)?"aria-current=page ":"").append("href='")
                .append(escape(BASE+url+suffix())).append("'>").append(label).append("</a>");
    }

    private record Person(String login,String first,String last,String avatar) {}
    private List<Person> relatives(Connection c) throws SQLException {
        var result = new ArrayList<Person>();
        try (var ps = c.prepareStatement("""
                SELECT DISTINCT p.login,p.first_name,p.last_name,p.ava_ar
                FROM effective_connections_state a JOIN effective_connections_state b
                  ON lower(a.login)=lower(b.to_login) AND lower(a.to_login)=lower(b.login)
                JOIN user_profile_state p ON lower(p.login)=lower(a.to_login)
                WHERE lower(a.login)=lower(?) AND (a.rel_type,b.rel_type) IN ((50,52),(52,50),(54,54))
                ORDER BY p.login LIMIT ? OFFSET ?
                """)) {
            ps.setString(1,login);
            ps.setInt(2,SIZE+1);
            ps.setInt(3,offset);
            try (var rows=ps.executeQuery()) {
                while(rows.next()) result.add(new Person(rows.getString(1),rows.getString(2),rows.getString(3),rows.getString(4)));
            }
        }
        return result;
    }

    private String channelCard(PublicChannelReader.Channel channel, UserProfileStateDAO.ProfileCard owner, String base) {
        String suffix = html ? "?html=1" : "";
        String name = (owner.firstName()+" "+owner.lastName()).trim();
        String id = AvatarValueParser.parse(owner.avatarAr()).ar();
        String avatar = id.matches("[a-zA-Z0-9_-]{43}")
                ? "<img class=portrait alt='' src='https://arweave.net/"+id+"'>"
                : "<span class=portrait>"+escape(login.substring(0,1).toUpperCase(Locale.ROOT))+"</span>";
        return "<aside><a class=identity href='"+escape(base+suffix)+"'>"
                +portrait(channel.title()==null || channel.title().isBlank()?login:channel.title().strip(),channel.avatar())+"<span>"+escape(channel.title())+"</span></a>"
                +"<small>"+escape(base.substring(BASE.length()))+"</small>"
                +"<div class=totals><span><b>"+channel.subscribers()+"</b>Подписчики</span><span><b>"+channel.total()+"</b>Публикации</span></div>"
                +"<p>"+escape(channel.description())+"</p>"
                +"<a href='"+escape(BASE+"about/"+base.substring(BASE.length())+suffix)+"'>О канале</a>"
                +"<footer>Владелец<a class=owner href='"+escape(BASE+"profile/"+login+suffix)+"'>"+avatar
                +"<span>"+escape(name.isBlank()?login:name)+"<small>"+escape(login)+"</small></span></a></footer></aside>";
    }

    private static String channelPath(String login,String slug) {
        return BASE+login+(slug.equalsIgnoreCase("stories") ? "" : "/"+slug);
    }

    private int articleId;
    private void article(PublicChannelReader.Post post,String base,UserProfileStateDAO.ProfileCard owner) {
        boolean original=post.ordinal()>0;
        String name=original?(owner.firstName()+" "+owner.lastName()).trim():post.name();
        String avatar=original?owner.avatarAr():post.avatar();
        String href=base+"/"+(original?post.ordinal():route.ordinal())+suffix()+"#comments";
        content.append("<article>");
        if (post.ordinal()>0) link(base+"/"+post.ordinal(),"№"+post.ordinal());

        var instant = Instant.ofEpochMilli(post.time());
        content.append("<time datetime='").append(instant).append("'>").append(DATE.format(instant)).append("</time>");
        content.append("<a class=byline href='").append(escape(BASE+"profile/"+post.author()+suffix())).append("'>")
                .append(portrait(post.author(),avatar)).append("<span>").append(escape(name.isBlank()?post.author():name))
                .append("<small>").append(escape(post.author())).append("</small></span></a>");
        String text = Objects.toString(post.text(),"");
        if (post.attachments()) text = PublicAttachment.render(text,content);
        if (original) content.append("<a class=body-link href='").append(escape(href)).append("'>");
        paragraph(text);
        if (original) content.append("</a>");
        if (post.stats()!=null) content.append(metrics(post.stats(),href,++articleId,original));
        content.append("</article>");
    }

    static String metrics(PublicChannelReader.Stats stats,String href,int index,boolean original) {
        String stars = new BigDecimal(stats.starCents()).movePointLeft(2).stripTrailingZeros().toPlainString();
        String target = "likes-"+index;
        return "<div class=metrics><button popovertarget="+target+" title='Лайки сияющих'>☀ "+stats.shining()+"</button>"
                +"<button popovertarget="+target+" title='Обычные лайки'>♡ "+stats.ordinary()+"</button>"
                +"<div popover class=like-details id="+target+"><button popovertarget="+target+" aria-label='Закрыть'>×</button>"
                +"<h3>Отметки «Нравится»</h3><p>☀ Сияющие <b>"+stats.shining()+"</b></p>"
                +"<p>Основные аккаунты <b>"+(stats.shining()+stats.ordinary())+"</b></p>"
                +"<p>Все аккаунты <b>"+stats.all()+"</b></p><small>Включая анонимные аккаунты и ботов. Основной статус не подтверждает уникальность человека.</small></div>"
                +(original ? "<a title='Ответы' href='"+escape(href)+"'>💬 "+stats.replies()+"</a>"
                +"<span title='Публичные репосты'>↻ "+stats.reposts()+"</span>"
                +"<span title='Поддержка'>⭐ "+stars+"</span>" : "")
                +(stats.ratings()>0 ? "<span>Оценки · "+stats.ratings()+"</span>" : "")+"</div>";
    }

    private void avatar(String id) {
        if (id!=null && id.matches("[a-zA-Z0-9_-]{43}"))
            content.append("<img class=avatar alt='' src='https://arweave.net/").append(id).append("'>");
    }

    private void paragraph(String text) {
        if (text==null || text.isBlank()) return;
        if (description.isEmpty()) description = text.substring(0,Math.min(text.length(),180));
        content.append("<p>").append(escape(text)).append("</p>");
    }

    private void row(String href,String label) {
        content.append("<div>");
        link(href,label);
        content.append("</div>");
    }

    private void link(String href,String label) {
        String suffix = html ? (href.contains("?") ? "&html=1" : "?html=1") : "";
        content.append("<a href=\"").append(escape(href+suffix)).append("\">").append(escape(label)).append("</a> ");
    }

    private void pagination(boolean more) { pagination(path,more); }
    private void pagination(String url,boolean more) {
        if (page>1) link(url+"?page="+(page-1),"← Назад");
        if (more) link(url+"?page="+(page+1),"Далее →");
    }

    static String escape(String text) {
        return Objects.toString(text,"").replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&#39;");
    }

    String document() {
        String canonical = path == null ? "" : "<link rel=canonical href=\""+escape(path+(page>1?"?page="+page:""))+"\">";
        String brand = profile ? "" : """
                <a class="brand" href="/"><img src="/img/logo.svg" alt="" width="30" height="30">Сияние</a>
                """;
        String bar = """
                <div id="shine-bar">
                  %s
                  <span id="guest-actions"><a href="/login">Войти</a><a class="primary" href="/register/welcome">Зарегистрироваться</a></span>
                  <a id="open-app" hidden class="primary" href="/" data-mode="%s">Открыть в приложении</a>
                </div>
                """.formatted(brand,status!=200 ? "home" : html ? "manual" : "auto");
        String side = sidebar.isEmpty() ? (profile ? "" : bar)
                : "<div class=channel-side>"+bar+sidebar+"</div>";
        String heading = profile ? "<header><span>СИЯНИЕ</span>"+bar+"</header>"
                : "<header>SHiNE</header><h1>"+escape(title)+"</h1>";
        String boot = """
                <script type=module>
                try {
                  const app=document.getElementById('open-app'),guest=document.getElementById('guest-actions');
                  const update=()=>{
                    const k=localStorage.getItem('SHiNE-autoStart');
                    guest.hidden=k==='1'||(k===null&&!!localStorage.getItem('shine-ui-current-session-v1'));
                    app.hidden=!guest.hidden;
                  };
                  update();
                  window.addEventListener('storage',update);
                  window.addEventListener('pageshow',update);
                  if(app.dataset.mode!=='home'){
                    const start=async()=>{
                      if(app.hidden||app.ariaBusy==='true')return;
                      app.ariaBusy='true';
                      try{await (await import('/app/entry.js')).start()}catch{}
                      finally{
                        app.ariaBusy='false';
                        if(app.isConnected)update();
                        else{
                          window.removeEventListener('storage',update);
                          window.removeEventListener('pageshow',update);
                        }
                      }
                    };
                    app.onclick=e=>{e.preventDefault();return start()};
                    if(app.dataset.mode==='auto'&&(matchMedia('(display-mode: standalone)').matches||navigator.standalone===true))await start();
                  }
                } catch {}
                </script>
                """;
        return """
                <!doctype html><html lang="ru"><head><meta charset="utf-8"><base href="/">
                <meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
                <title>%1$s · SHiNE</title><meta property="og:title" content="%1$s">
                <meta name="description" content="%2$s"><meta property="og:description" content="%2$s">%3$s
                <style id="public-style">
                :root{color-scheme:light dark;font:17px/1.55 system-ui,sans-serif}
                body{margin:0;background:#f4f6fb;color:#17233b}main{max-width:44rem;margin:auto;padding:1.2rem;overflow-wrap:anywhere}
                header{font-size:1.3rem;font-weight:800;letter-spacing:.04em}h1{line-height:1.15;font-size:1.65rem}
                a{color:#2357af;text-underline-offset:.2em;margin-right:.8rem}nav,div{padding:.5rem 0}
                article{background:white;border-radius:1rem;padding:1rem;margin:1rem 0}
                p{white-space:pre-wrap}time{font-size:.82rem;opacity:.76}img{display:block;max-width:100%%;margin:.8rem 0}
                .avatar{width:5rem;height:5rem;border-radius:50%%;object-fit:cover}
                @media(prefers-color-scheme:dark){body{background:#121419;color:#eef2fa}article{background:#202532}a{color:#9bc5ff}}
                aside{background:white;border-radius:1.1rem;padding:1.15rem;box-shadow:0 6px 26px #1624430a}
                .identity,.owner{font-weight:650;text-decoration:none;margin:0}small{display:block;opacity:.72;font-weight:400}
                footer{font-size:.85rem;border-top:1px solid #8795ab44;padding-top:.8rem;margin-top:1rem}
                .owner{display:flex;align-items:center;gap:.8rem;margin-top:.4rem;font-size:1rem}
                .portrait{width:3rem;height:3rem;flex:none;border-radius:50%%;object-fit:cover;margin:0;display:grid;place-items:center;background:#4059a9;color:white}
                .feed{display:grid;gap:1rem;grid-template-columns:minmax(0,1fr);align-items:start}
                .feed h1{font-size:1.35rem}.feed article{margin-top:0}.feed article img{border-radius:.7rem;margin-inline:auto}
                header{color:#648ae2}.feed time{float:right;font-size:.73rem}.feed p{clear:both}
                @media(min-width:940px){.feed{max-width:62rem;grid-template-columns:minmax(0,1fr) 19rem;gap:1.6rem}
                .channel-side{grid-column:2;grid-row:1;position:sticky;top:calc(1.2rem + env(safe-area-inset-top));max-height:calc(100dvh - 2.4rem - env(safe-area-inset-top));overflow:auto}
                .feed section{grid-column:1;grid-row:1}}
                @media(max-width:939px){aside p,aside>small,aside>.identity{display:none}aside{display:flex;align-items:center;justify-content:space-between;padding:.75rem}
                footer{border:0;padding:0;margin:0;font-size:0}.owner{margin:0}.portrait{width:2.4rem;height:2.4rem}}
                @media(prefers-color-scheme:dark){aside{background:#202532}}
                body{background:linear-gradient(#eef2facf,#eef2facf),url('/img/shine-sky.webp') 0 0/520px fixed}
                .feed section,.profile section{background:#fff;border-radius:22px;padding:clamp(14px,4vw,32px)}
                .feed section{padding:1rem}.feed article{border-top:1px solid #8795ab44;border-radius:0}
                .profile{max-width:42rem}.profile section{overflow:hidden;position:relative}
                .profile section:before{content:"";position:absolute;top:12px;right:-30px;width:210px;height:210px;background:url('/img/logo.svg') center/contain no-repeat;opacity:.12;pointer-events:none}
                .profile header{position:relative;display:grid;grid-template-columns:1fr auto 1fr;align-items:center;gap:.45rem;font-size:.86rem}
                .profile header>span{letter-spacing:.2em}.hero,.channel{display:flex;align-items:center;gap:1rem}
                .hero{position:relative;padding:1.55rem 0}.hero .portrait{width:clamp(64px,18vw,96px);height:auto;aspect-ratio:1;font-size:2rem}
                .hero h1{margin:0;font-size:clamp(20px,5vw,30px)}.hero small{font-size:1rem;margin-top:.4rem}
                nav{display:flex;justify-content:space-between;border-bottom:1px solid #8795ab44;padding:0;margin-bottom:1.2rem}
                nav a,.channel,.people a{text-decoration:none;margin:0;font-weight:600}
                nav a{padding:.85rem 0;font-size:clamp(12px,3.55vw,16px);color:inherit}
                nav [aria-current]{color:#6683ec;border-bottom:3px solid currentColor}
                .channel{padding:1rem 0;border-bottom:1px solid #8795ab33}
                .people{display:grid;grid-template-columns:repeat(auto-fit,minmax(98px,1fr));list-style:none;padding:0;margin:1.8rem 0}
                .people li{border-top:1px solid #8795ab66;text-align:center;font-size:.85rem}
                .people li:before{content:"";display:block;width:1px;height:18px;margin:auto;background:#8795ab88}
                .people .portrait{margin:0 auto .45rem}.profile h2{font-size:1.07rem}
                .metrics,.totals{display:flex;align-items:center;gap:1.15rem;flex-wrap:wrap;font-size:.92rem;font-variant-numeric:tabular-nums}
                .metrics span:first-child{color:#ac6500}.metrics a{margin:0;text-decoration:none}
                .totals{font-size:.77rem}.totals b{display:block;font-size:1.15rem}
                .feed article{display:flow-root}.feed time{font-size:.72rem}
                @media(prefers-color-scheme:dark){.metrics span:first-child{color:#ffcb54}}
                @media(max-width:939px){aside .totals{display:none}.feed section>.totals{display:flex}}
                @media(min-width:940px){.feed section>.totals{display:none}}
                body{padding-top:env(safe-area-inset-top)}
                .channel-side{display:grid;gap:.8rem;padding:0;min-width:0}
                #shine-bar{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:.4rem;background:#fff;color:#1b2950;padding:.45rem;border-radius:1.15rem;box-shadow:0 4px 24px #11193224;font-size:.9rem;font-weight:600}
                #shine-bar a:not([hidden]),#guest-actions:not([hidden]){display:flex;align-items:center;gap:.35rem}
                #shine-bar a{margin:0;color:inherit;text-decoration:none;padding:.55rem .65rem;border-radius:.8rem}
                #shine-bar a:hover{background:#6683ec22}
                #shine-bar .brand{padding:.2rem .4rem;letter-spacing:.025em}
                #shine-bar img{margin:0}
                #shine-bar .primary{color:white;background:#4059c3}
                #shine-bar .primary:hover{background:#334ba8}
                #shine-bar [aria-busy=true]{cursor:progress;opacity:.7}
                .channel-side #shine-bar{font-size:.77rem}
                .channel-side #shine-bar a{padding:.52rem .35rem}
                .channel-side #shine-bar img{width:24px;height:24px}
                .profile #shine-bar{grid-column:2;justify-self:center;justify-content:center;background:transparent;box-shadow:none;padding:0;font-size:.84rem;letter-spacing:normal}
                #guest-actions{margin-left:auto;flex-wrap:wrap;justify-content:flex-end}
                @media(min-width:940px){.channel-side #shine-bar .brand{width:100%%;justify-content:center}
                .channel-side #guest-actions,.channel-side #open-app{width:100%%;justify-content:center}}
                main>#shine-bar{margin-bottom:1rem}
                .profile #guest-actions{margin:0;justify-content:center}
                @media(max-width:560px){
                  .profile header{grid-template-columns:minmax(0,1fr)}
                  .profile #shine-bar{grid-column:1;grid-row:1}
                }
                @media(max-width:500px){
                  #shine-bar,.profile #shine-bar,.channel-side #shine-bar{font-size:clamp(.72rem,3.55vw,.9rem);gap:.15rem;padding:.3rem}
                  #shine-bar a,#shine-bar .brand,.channel-side #shine-bar a{padding:.55rem .32rem}
                  .profile header>span{font-size:.72rem;letter-spacing:.08em}
                  #shine-bar img{width:22px;height:22px}
                  #guest-actions:not([hidden]){gap:.1rem}
                }
                @media(prefers-color-scheme:dark){#shine-bar{background:#212a46;color:#f5f7ff}}
                @media(prefers-color-scheme:dark){body{background:linear-gradient(#0b1021b3,#0b1021b3),url('/img/shine-sky.webp') 0 0/520px fixed}
                .feed section,.profile section{background:#202532}}
                @media(max-width:500px){main{padding:.55rem}}
                aside .identity .portrait{width:3.4rem;height:3.4rem;font-size:1.45rem;background:linear-gradient(140deg,#d37634,#a3396b);box-shadow:0 3px 12px #a3396b33}
                aside a.identity,.byline{display:flex;align-items:center;gap:.8rem;margin:0;font-weight:650;text-decoration:none}
                .byline{clear:both;width:fit-content;padding:.6rem 0}.byline .portrait{width:2.6rem;height:2.6rem}
                .body-link{display:block;color:inherit;text-decoration:none;margin:0}.empty{opacity:.65}
                .metrics button{color:inherit;background:none;border:0;cursor:pointer;font:inherit;padding:.45rem 0}
                .metrics>button:first-child{color:#d28a16}.like-details{border:0;border-radius:20px;padding:1.4rem;width:min(78vw,21rem);box-shadow:0 12px 48px #0004}
                .like-details::backdrop{background:#10162777}.like-details button,.like-details b{float:right}
                .like-details h3{margin:.25rem 0 1.4rem}.like-details p{border-bottom:1px solid #8795ab44;padding-bottom:.65rem}
                @media(max-width:939px){.feed aside{flex-wrap:wrap;gap:.7rem}aside a.identity{width:100%%}}
                </style></head><body><main id="public-page" class="%6$s">%7$s<section>%8$s%4$s</section></main>%5$s</body></html>
                """.formatted(escape(title),escape(description.isEmpty()?title:description),canonical,content,boot,profile?"profile":sidebar.isEmpty()?"":"feed",side,heading);
    }
}
