package server.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.jetty.websocket.api.Session;
import server.archive.registration.ExternalRegistrar;
import server.archive.registration.FreeRegistrationApiBootstrap;
import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.JsonInboundProcessor;
import java.util.Base64;
import java.util.Map;

/** Отдельная роль на /ws. Не допускает перехода в обычную пользовательскую авторизацию. */
final class RegistrarSocket implements ExternalRegistrar.Peer {
    private static final ObjectMapper JSON=new ObjectMapper();
    private final Session session;
    private final ConnectionContext ctx;
    private ExternalRegistrar.Challenge challenge;
    private volatile boolean dedicated;
    RegistrarSocket(Session session,ConnectionContext ctx){this.session=session;this.ctx=ctx;}
    boolean dedicated(){return dedicated;}
    static String operation(String raw){try{return JSON.readTree(raw).path("op").asText();}catch(Exception e){return "";}}
    @Override public boolean open(){return session.isOpen();}
    @Override public synchronized void send(Map<String,Object> request) throws Exception {session.getRemote().sendString(JSON.writeValueAsString(request));}
    private synchronized void sendRaw(String raw) throws Exception {if(raw!=null)session.getRemote().sendString(raw);}
    @Override public void disconnect(){session.close(1008,"Registrar connection expired");}
    void closed(){ExternalRegistrar r=FreeRegistrationApiBootstrap.externalRegistrar();if(r!=null)r.detach(this);}
    void process(String raw) throws Exception {
        JsonNode node=JSON.readTree(raw), p=node.path("payload");
        String op=node.path("op").asText(), id=node.path("requestId").asText();
        ExternalRegistrar r=FreeRegistrationApiBootstrap.externalRegistrar();
        if(id.isBlank() || id.length()>128 || raw.length()>8192){disconnect();return;}
        if(r==null){reply(op,id,503,Map.of());return;}
        switch(op){
            case "RegistrarChallenge" -> {
                if(!ctx.isAnonymous() || ctx.isServerConnection() || r.isPeer(this)){reply(op,id,403,Map.of());return;}
                dedicated=true;
                try{challenge=r.challenge(p.path("namespace").asText());reply(op,id,200,Map.of("nonce",challenge.nonce(),"expiresAtMs",challenge.expiresAtMs(),"serverLogin",challenge.serverLogin()));}
                catch(IllegalArgumentException e){challenge=null;reply(op,id,403,Map.of());}
            }
            case "RegistrarConnect" -> {
                var c=challenge;challenge=null;
                boolean ok=false;
                try{ok=dedicated && ctx.isAnonymous() && "1.1".equals(p.path("version").asText()) &&
                    r.authenticate(c,p.path("namespace").asText(),p.path("timeMs").asLong(),Base64.getDecoder().decode(p.path("signatureB64").asText())) && r.attach(this);}
                catch(Exception ignored){}
                if(ok){ctx.setAuthenticationStatus(ConnectionContext.AUTH_STATUS_REGISTRAR);reply(op,id,200,Map.of());}
                else {reply(op,id,403,Map.of());disconnect();}
            }
            case "RegistrarSignResult" -> {
                if(!r.isPeer(this)){disconnect();return;}
                int status=node.path("status").asInt(500);byte[] item=null;
                if(status==200)try{item=Base64.getDecoder().decode(p.path("dataItemB64").asText());}catch(IllegalArgumentException ignored){}
                r.result(this,id,status,item); // событие-ответ, без дополнительного ACK
            }
            case "Ping" -> {
                if(!r.isPeer(this)){disconnect();return;}
                r.ping(this);sendRaw(JsonInboundProcessor.processJson(raw,ctx));
            }
            default -> {reply(op,id,403,Map.of());disconnect();}
        }
    }
    private void reply(String op,String id,int status,Map<String,Object> payload) throws Exception {
        send(Map.of("op",op,"requestId",id,"status",status,"payload",payload));
    }
}
