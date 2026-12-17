package server.archive;
import server.archive.registration.*;
import server.logic.ws_protocol.JSON.handlers.registration.RegistrationServiceException;
import sync.util.Base58Util;
import utils.crypto.Ed25519Util;
import javax.sql.DataSource;
import java.sql.*;
import java.lang.reflect.Proxy;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
public class ExternalRegistrarCheck {
 static <T> T mock(Class<T> cls,java.lang.reflect.InvocationHandler h){return cls.cast(Proxy.newProxyInstance(cls.getClassLoader(),new Class[]{cls},h));}
 static DataSource db(byte[] owner){return mock(DataSource.class,(obj,m,a)->{
  if(!m.getName().equals("getConnection"))throw new UnsupportedOperationException(m.getName());
  return mock(Connection.class,(o,method,args)->switch(method.getName()){
   case "close","setReadOnly"->null;
   case "prepareStatement"->mock(PreparedStatement.class,(po,pm,pa)->switch(pm.getName()){
    case "close","setString"->null;
    case "executeQuery"->mock(ResultSet.class,(ro,rm,ra)->switch(rm.getName()){
     case "close"->null;case "next"->true;case "getInt"->2;case "getString"->ra[0].equals("registrar_pubkey")?Base58Util.encode(owner):"testserver";default->throw new UnsupportedOperationException(rm.getName());});
    default->throw new UnsupportedOperationException(pm.getName());});
   default->throw new UnsupportedOperationException(method.getName());});});}
 static void require(boolean x){if(!x)throw new AssertionError();}
 static void expect503(ExternalRegistrar reg) throws Exception {try{reg.issue("Example@free",new byte[32],new byte[32],new byte[32],new byte[32]);throw new AssertionError("Expected failure");}catch(RegistrationServiceException e){require(e.status()==503);}}
 public static void main(String[] args)throws Exception{
  byte[] seed=new byte[32],owner=Ed25519Util.derivePublicKey(seed);
  try(ExternalRegistrar reg=new ExternalRegistrar(db(owner),"free","testserver")){
   expect503(reg);var c=reg.challenge("free");long t=System.currentTimeMillis();byte[] msg=("SHINE_REGISTRAR_CONNECT_V1_1:testserver:free:"+t+":"+c.nonce()).getBytes(StandardCharsets.UTF_8);byte[] sig=Ed25519Util.sign(msg,seed);
   require(!reg.authenticate(c,"free",t,Ed25519Util.sign(("SHINE_REGISTRAR_CONNECT_V1:testserver:free:"+t+":"+c.nonce()).getBytes(StandardCharsets.UTF_8),seed)));
   require(reg.authenticate(c,"free",t,sig));sig[0]^=1;require(!reg.authenticate(c,"free",t,sig));
   BlockingQueue<Map<String,Object>> queue=new LinkedBlockingQueue<>();
   ExternalRegistrar.Peer peer=new ExternalRegistrar.Peer(){public boolean open(){return true;}public void send(Map<String,Object> request){queue.add(request);}public void disconnect(){}};
   ExternalRegistrar.Peer stranger=new ExternalRegistrar.Peer(){public boolean open(){return true;}public void send(Map<String,Object> request){}public void disconnect(){}};
   require(reg.attach(peer));require(!reg.attach(stranger));
   var executor=Executors.newSingleThreadExecutor();try{
    var f=executor.submit(()->reg.issue("Example@free",new byte[32],new byte[32],new byte[32],new byte[32]));
    var request=queue.poll(2,TimeUnit.SECONDS);require(request!=null);String id=(String)request.get("requestId");
    reg.result(stranger,id,200,new byte[]{9});require(!f.isDone());reg.result(peer,"unknown",200,new byte[]{9});require(!f.isDone());reg.result(peer,id,200,new byte[]{1,2});require(Arrays.equals(f.get(2,TimeUnit.SECONDS),new byte[]{1,2}));
    var f2=executor.submit(()->reg.issue("Example@free",new byte[32],new byte[32],new byte[32],new byte[32]));require(queue.poll(2,TimeUnit.SECONDS)!=null);reg.detach(peer);try{f2.get(2,TimeUnit.SECONDS);throw new AssertionError("Expected disconnect");}catch(ExecutionException e){require(e.getCause() instanceof RegistrationServiceException x&&x.status()==503);}
   }finally{executor.shutdownNow();}
  }System.out.println("PASS: challenge signature, wrong key, disconnected, exclusive peer, request correlation, wrong peer, disconnect while pending");
 }
}
