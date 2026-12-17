package server.logic.ws_protocol.JSON.handlers.registration;

import server.logic.ws_protocol.JSON.ConnectionContext;
import server.logic.ws_protocol.JSON.entyties.Net_Request;
import server.logic.ws_protocol.JSON.entyties.Net_Response;
import server.logic.ws_protocol.JSON.handlers.JsonMessageHandler;
import server.logic.ws_protocol.JSON.utils.NetExceptionResponseFactory;
import server.logic.ws_protocol.WireCodes;

/** API доступно анонимному клиенту, но без разрешения приватных операций. */
public final class Net_Registration_Handler implements JsonMessageHandler {
    private final String operation;
    private static final java.util.Map<ConnectionContext, long[]> LIMITS =
         java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static long globalMinute=-1;
    private static int globalHits=0;
    private static boolean throttled(ConnectionContext ctx) {
        long minute=System.currentTimeMillis()/60000L;
        synchronized (LIMITS) {
            if(globalMinute!=minute){globalMinute=minute;globalHits=0;}
            if(++globalHits>1200) return true;
            if(ctx==null) return false;
            long[] bucket=LIMITS.computeIfAbsent(ctx, c->new long[]{minute,0});
            if(bucket[0]!=minute){bucket[0]=minute;bucket[1]=0;}
            return ++bucket[1]>30;
        }
    }
    public Net_Registration_Handler(String operation) { this.operation=operation; }
    @Override public Net_Response handle(Net_Request base, ConnectionContext ctx) throws Exception {
        Net_Registration_Request request=(Net_Registration_Request)base;
        if (throttled(ctx)) return NetExceptionResponseFactory.error(request,429,"RATE_LIMITED","Слишком много запросов регистрации");
        RegistrationApiBridge.Service service=RegistrationApiBridge.get();
        if (service==null) return NetExceptionResponseFactory.error(request,503,"REGISTRATION_UNAVAILABLE","Регистрация на сервере пока не настроена");
        try {
            java.util.Map<String,Object> values=service.execute(operation,request);
            Net_Registration_Response out=new Net_Registration_Response();
            out.setOp(request.getOp()); out.setRequestId(request.getRequestId());
            out.setStatus(WireCodes.Status.OK); out.setValues(values);
            return out;
        } catch (RegistrationServiceException e) {
            return NetExceptionResponseFactory.error(request,e.status(),"REGISTRAR_ERROR","Регистратор не выдал сертификат");
        } catch (IllegalArgumentException e) {
            // Без echo исходного email, чтобы не публиковать PII в ответе/логе.
            return NetExceptionResponseFactory.error(request,400,"INVALID_REGISTRATION_INPUT","Данные регистрации не прошли проверку");
        } catch (IllegalStateException e) {
            return NetExceptionResponseFactory.error(request,409,"REGISTRATION_CONFLICT","Регистрация недоступна или данные уже заняты");
        }
    }
}
