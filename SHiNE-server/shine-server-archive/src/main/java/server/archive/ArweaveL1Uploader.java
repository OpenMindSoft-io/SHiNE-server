package server.archive;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.*;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PSSParameterSpec;
import java.security.spec.RSAPrivateCrtKeySpec;
import java.time.Duration;
import java.util.*;

/** Existing native Arweave L1 transport adapted to upload in-memory ANS-104 bundles. */
public final class ArweaveL1Uploader {
    private static final Logger log = LoggerFactory.getLogger(ArweaveL1Uploader.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64D = Base64.getUrlDecoder();

    public record Tag(String name, String value) {}
    public record UploadResult(String txId, byte[] txIdBytes) {}

    private final ArweaveBlocksConfig cfg;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private volatile Wallet wallet;

    public ArweaveL1Uploader(ArweaveBlocksConfig cfg) { this.cfg = Objects.requireNonNull(cfg); }

    public UploadResult upload(byte[] data, List<Tag> tags) throws Exception {
        if (data == null || data.length == 0) throw new IllegalArgumentException("Arweave upload data is empty");
        Wallet w = wallet();
        String gateway = trimGateway(cfg.publishGateway());
        ArweaveMerkle.Prepared merkle = ArweaveMerkle.prepare(data);
        String anchor = getRequiredText(gateway, "/tx_anchor");
        String reward = getRequiredText(gateway, "/price/" + data.length);
        if (!reward.matches("^\\d+$")) throw new IOException("Bad Arweave price: " + reward);
        verifyBalance(gateway, w.address(), reward);

        List<List<byte[]>> tagList = new ArrayList<>();
        List<Map<String,String>> jsonTags = new ArrayList<>();
        for (Tag tag : tags == null ? List.<Tag>of() : tags) addTag(jsonTags, tagList, tag.name(), tag.value());

        byte[] signaturePayload = deepHash(List.of(
                utf8("2"), b64Decode(w.owner()), new byte[0], utf8("0"), utf8(reward),
                b64Decode(anchor), tagList, utf8(Integer.toString(data.length)), merkle.dataRoot()
        ));
        byte[] rawSignature = signPayload(w.privateKey(), signaturePayload);
        byte[] txIdBytes = sha256(rawSignature);
        String txId = b64(txIdBytes);

        Map<String,Object> tx = new LinkedHashMap<>();
        tx.put("format",2); tx.put("id",txId); tx.put("last_tx",anchor); tx.put("owner",w.owner());
        tx.put("tags",jsonTags); tx.put("target",""); tx.put("quantity","0");
        tx.put("data_root",b64(merkle.dataRoot())); tx.put("data_size",Integer.toString(data.length)); tx.put("data","");
        tx.put("reward",reward); tx.put("signature",b64(rawSignature));
        postJsonExpect2xx(gateway + "/tx", tx, Duration.ofSeconds(60));

        for (int i=0;i<merkle.chunks().size();i++) {
            ArweaveMerkle.Chunk meta=merkle.chunks().get(i); ArweaveMerkle.Proof proof=merkle.proofs().get(i);
            Map<String,Object> body=new LinkedHashMap<>();
            body.put("data_root",b64(merkle.dataRoot())); body.put("data_size",Integer.toString(data.length));
            body.put("data_path",b64(proof.proof())); body.put("offset",Long.toString(proof.offset()));
            body.put("chunk",b64(ArweaveMerkle.readChunk(data,meta)));
            postChunkWithRetry(gateway,body,i,merkle.chunks().size());
        }
        if (cfg.minConfirmations() > 0) waitForConfirmations(txId);
        log.info("ANS-104 bundle uploaded to Arweave: tx={} bytes={} items-transported",txId,data.length);
        return new UploadResult(txId,txIdBytes);
    }

    private int waitForConfirmations(String txId) throws Exception {
        String gateway=trimGateway(cfg.publishGateway());
        long deadline=System.currentTimeMillis()+cfg.confirmTimeoutMinutes()*60_000L; int last=0;
        while(System.currentTimeMillis()<deadline){
            HttpRequest req=HttpRequest.newBuilder(URI.create(gateway+"/tx/"+txId+"/status")).timeout(Duration.ofSeconds(20)).GET().build();
            HttpResponse<String> resp=http.send(req,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if(resp.statusCode()==200){JsonNode j=MAPPER.readTree(resp.body());last=j.path("number_of_confirmations").asInt(0);if(last>=cfg.minConfirmations())return last;}
            else if(resp.statusCode()!=202&&resp.statusCode()!=404)log.warn("Arweave status tx={} HTTP {}",txId,resp.statusCode());
            Thread.sleep(cfg.confirmPollSeconds()*1000L);
        }
        throw new IOException("Arweave confirmation timeout for "+txId+", last="+last);
    }

    private void postChunkWithRetry(String gateway,Map<String,Object> body,int index,int total)throws Exception{
        Exception last=null;
        for(int attempt=1;attempt<=12;attempt++)try{postJsonExpect2xx(gateway+"/chunk",body,Duration.ofSeconds(60));return;}catch(Exception e){last=e;if(attempt==12)break;Thread.sleep(5000L);}
        throw new IOException("Failed Arweave chunk "+(index+1)+"/"+total,last);
    }
    private void postJsonExpect2xx(String url,Object body,Duration timeout)throws Exception{
        HttpRequest req=HttpRequest.newBuilder(URI.create(url)).timeout(timeout).header("Content-Type","application/json").header("Accept","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(body),StandardCharsets.UTF_8)).build();
        HttpResponse<String> resp=http.send(req,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if(resp.statusCode()<200||resp.statusCode()>=300)throw new IOException("HTTP "+resp.statusCode()+" "+safe(resp.body()));
    }
    private void verifyBalance(String gateway,String address,String reward)throws Exception{
        String balance=getRequiredText(gateway,"/wallet/"+address+"/balance");
        if(balance.matches("^\\d+$")&&new BigInteger(balance).compareTo(new BigInteger(reward))<0)throw new IllegalStateException("Not enough AR: balance="+balance+" reward="+reward);
    }
    private String getRequiredText(String gateway,String path)throws Exception{
        HttpRequest req=HttpRequest.newBuilder(URI.create(gateway+path)).timeout(Duration.ofSeconds(20)).GET().build();
        HttpResponse<String> resp=http.send(req,HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if(resp.statusCode()<200||resp.statusCode()>=300)throw new IOException("Arweave HTTP "+resp.statusCode()+" for "+path+": "+safe(resp.body()));
        String s=resp.body()==null?"":resp.body().trim();if(s.isBlank())throw new IOException("Empty Arweave response for "+path);return s;
    }
    private Wallet wallet()throws Exception{
        Wallet local=wallet;if(local!=null)return local;synchronized(this){if(wallet!=null)return wallet;
            JsonNode jwk=MAPPER.readTree(Files.readString(cfg.walletJwkPath(),StandardCharsets.UTF_8));String owner=required(jwk,"n");
            PrivateKey pk=buildPrivateKey(jwk);String address=b64(sha256(b64Decode(owner)));return wallet=new Wallet(owner,address,pk);}
    }
    private static PrivateKey buildPrivateKey(JsonNode jwk)throws GeneralSecurityException{
        RSAPrivateCrtKeySpec spec=new RSAPrivateCrtKeySpec(big(required(jwk,"n")),big(required(jwk,"e")),big(required(jwk,"d")),big(required(jwk,"p")),big(required(jwk,"q")),big(required(jwk,"dp")),big(required(jwk,"dq")),big(required(jwk,"qi")));
        return KeyFactory.getInstance("RSA").generatePrivate(spec);
    }
    private static byte[] signPayload(PrivateKey key,byte[] payload)throws GeneralSecurityException{
        Signature s=Signature.getInstance("RSASSA-PSS");s.setParameter(new PSSParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,32,1));s.initSign(key);s.update(payload);return s.sign();
    }
    private static byte[] deepHash(Object data)throws GeneralSecurityException{
        if(data instanceof List<?> list){byte[] acc=sha384(utf8("list"+list.size()));for(Object item:list)acc=sha384(concat(acc,deepHash(item)));return acc;}
        if(!(data instanceof byte[] bytes))throw new IllegalArgumentException("deepHash byte[]/List expected");return sha384(concat(sha384(utf8("blob"+bytes.length)),sha384(bytes)));
    }
    private static void addTag(List<Map<String,String>> json,List<List<byte[]>> raw,String name,String value){byte[]n=utf8(name),v=utf8(value);Map<String,String>m=new LinkedHashMap<>();m.put("name",b64(n));m.put("value",b64(v));json.add(m);raw.add(List.of(n,v));}
    private static String required(JsonNode n,String f){String s=n==null?"":n.path(f).asText("").trim();if(s.isBlank())throw new IllegalStateException("Arweave JWK missing "+f);return s;}
    private static BigInteger big(String s){return new BigInteger(1,b64Decode(s));}
    private static String trimGateway(String s){return(s==null?"https://arweave.net":s.trim()).replaceAll("/+$","");}
    private static byte[] utf8(String s){return String.valueOf(s==null?"":s).getBytes(StandardCharsets.UTF_8);}
    private static byte[] b64Decode(String s){return B64D.decode(s);}private static String b64(byte[]b){return B64.encodeToString(b);}
    private static byte[] sha256(byte[]b)throws GeneralSecurityException{return MessageDigest.getInstance("SHA-256").digest(b);}private static byte[] sha384(byte[]b)throws GeneralSecurityException{return MessageDigest.getInstance("SHA-384").digest(b);}
    private static byte[] concat(byte[]...a){int n=0;for(byte[]x:a)n=Math.addExact(n,x.length);byte[]o=new byte[n];int p=0;for(byte[]x:a){System.arraycopy(x,0,o,p,x.length);p+=x.length;}return o;}
    private static String safe(String s){s=String.valueOf(s==null?"":s).replace('\n',' ').replace('\r',' ').trim();return s.length()<=250?s:s.substring(0,250)+"...";}
    private record Wallet(String owner,String address,PrivateKey privateKey){}
}
