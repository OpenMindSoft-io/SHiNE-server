package server.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import server.archive.registration.FreeRegistrationApiBootstrap;
import server.logic.ws_protocol.JSON.ActiveConnectionsRegistry;
import shine.db.DbController;
import utils.config.AppConfig;
import java.io.IOException;
import java.util.*;

/** Публичные агрегаты; не содержит идентификаторов пользователей/сессий или секретов. */
final class ServerStatusServlet extends HttpServlet {
    private static final ObjectMapper JSON=new ObjectMapper();
    private static Map<String,Object> cached;
    private static long cacheAt;
    private static synchronized Map<String,Object> registered() throws Exception {
        if(cached!=null && System.nanoTime()-cacheAt<10_000_000_000L)return cached;
        long total=0,free=0,paid=0;List<Map<String,Object>> namespaces=new ArrayList<>();
        try(var c=DbController.getInstance().getConnection();var q=c.prepareStatement("""
            SELECT COALESCE(n.namespace,i.namespace,'') AS namespace, count(i.normalized_login) AS total,
                   count(*) FILTER (WHERE i.registration_status='FREE_CERT') AS free,
                   count(*) FILTER (WHERE i.registration_status='PAID') AS paid
            FROM shine_namespace_current n FULL OUTER JOIN user_identity_current i ON i.namespace=n.namespace
            GROUP BY COALESCE(n.namespace,i.namespace,'') ORDER BY 1
            """);var rs=q.executeQuery()){
            while(rs.next()){long t=rs.getLong("total"),f=rs.getLong("free"),p=rs.getLong("paid");total+=t;free+=f;paid+=p;
                namespaces.add(Map.of("namespace",rs.getString("namespace"),"total",t,"free",f,"paid",p));}
        }
        cached=Map.of("total",total,"free",free,"paid",paid,"namespaces",List.copyOf(namespaces));cacheAt=System.nanoTime();return cached;
    }
    @Override protected void doGet(HttpServletRequest req,HttpServletResponse resp)throws IOException{
        resp.setHeader("Cache-Control","no-store");resp.setHeader("X-Content-Type-Options","nosniff");
        if("/status".equals(req.getServletPath())){resp.setContentType("text/html;charset=UTF-8");resp.getWriter().write(HTML);return;}
        resp.setContentType("application/json;charset=UTF-8");
        try{
            var active=ActiveConnectionsRegistry.getInstance().getAllConnectionsSnapshot().stream().filter(c->c.isAuthenticatedUser() && c.getWsSession()!=null && c.getWsSession().isOpen()).toList();
            long users=active.stream().map(c->c.getLogin()).filter(Objects::nonNull).map(s->s.toLowerCase(Locale.ROOT)).distinct().count();
            long sessions=active.stream().map(c->c.getSessionId()).filter(Objects::nonNull).distinct().count();
            var external=FreeRegistrationApiBootstrap.externalRegistrar();var cfg=AppConfig.getInstance();
            Map<String,Object> registrar=Map.of("mode",external!=null?"external":cfg.getBoolean("freeRegistration.enabled",false)?"local":"disabled",
                "namespace",cfg.getStringOrEmpty("freeRegistration.namespace"),"connected",external!=null && external.connected());
            JSON.writeValue(resp.getWriter(),Map.of("serverVersion",cfg.getStringOrEmpty("server.version"),"serverStatus","ONLINE","updatedAtMs",System.currentTimeMillis(),"registered",registered(),"online",Map.of("users",users,"sessions",sessions),"registrar",registrar));
        }catch(Exception e){resp.setStatus(503);JSON.writeValue(resp.getWriter(),Map.of("serverStatus","DEGRADED","error","Statistics unavailable"));}
    }
    private static final String HTML="""
        <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>SHiNE Server Status</title>
        <style>body{background:#101820;color:#e3edf2;font:16px system-ui;max-width:760px;margin:32px auto;padding:0 20px}h1{color:#7ee6c4}section{border:1px solid #334b56;border-radius:12px;padding:18px;margin:16px 0}table{width:100%;border-collapse:collapse}td,th{text-align:left;padding:8px;border-bottom:1px solid #334b56}small{color:#aabdc7}</style></head>
        <body><h1>SHiNE Server Status</h1><p id="status">Loading…</p><section><h2>Registrar</h2><p id="registrar"></p></section><section><h2>Registered users</h2><p id="registered"></p><table><thead><tr><th>Namespace</th><th>Total</th><th>Free</th><th>Paid</th></tr></thead><tbody id="rows"></tbody></table></section><section><h2>Online</h2><p id="online"></p></section><small id="updated"></small>
        <script>const el=id=>document.getElementById(id);async function refresh(){try{const r=await fetch('/api/status',{cache:'no-store'});if(!r.ok)throw Error();const d=await r.json();el('status').textContent=d.serverStatus+' · '+d.serverVersion;const a=d.registrar;el('registrar').textContent=a.mode+' · @'+a.namespace+' · '+(a.mode==='external'?(a.connected?'CONNECTED':'DISCONNECTED'):'not external');const n=d.registered;el('registered').textContent='Total: '+n.total+' | Free: '+n.free+' | Paid: '+n.paid;el('rows').replaceChildren();for(const x of n.namespaces){const tr=document.createElement('tr');for(const v of [x.namespace?'@'+x.namespace:'(no namespace)',x.total,x.free,x.paid]){const td=document.createElement('td');td.textContent=v;tr.append(td)}el('rows').append(tr)}el('online').textContent='Users: '+d.online.users+' | Sessions: '+d.online.sessions;el('updated').textContent='Updated: '+new Date(d.updatedAtMs).toLocaleString()+' · Refresh every minute';}catch(e){el('status').textContent='Statistics unavailable (last successful values may be stale)'}}refresh();setInterval(refresh,60000);</script></body></html>
        """;
}
