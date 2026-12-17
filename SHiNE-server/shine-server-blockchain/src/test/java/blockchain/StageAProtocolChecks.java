package blockchain;

import blockchain.body.*;
import utils.crypto.Ed25519Util;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import static blockchain.MsgSubType.*;

/** Запускается и из Gradle/JUnit, и автономно через javac --release 17. */
public final class StageAProtocolChecks {
    private static int count;
    private static final byte[] ZERO = new byte[32], HASH = ProtocolHash.sha256(new byte[]{1});
    private static final long NOW = 1700001000L;
    private static final byte[] SEED = new byte[32];

    private static final byte[] OWNER = Ed25519Util.derivePublicKey(SEED);
    private static final HexFormat HEX = HexFormat.of();
    private static void ok(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
        count++;
    }
    private static void eq(byte[] a, byte[] b, String label) { ok(Arrays.equals(a,b), label); }
    private static void bad(Runnable r, String label) {
        try { r.run(); } catch (IllegalArgumentException expected) { count++; return; }
        throw new AssertionError("Ожидался отказ: " + label);
    }
    private static CoreRecord core(int number, CoreRecord.Line line, ContentRecord content, byte[] id) {
        return new CoreRecord(number == 0 ? ZERO : HASH, number, NOW, content.contentHash32(), id, line, new byte[64], number==0?ZERO:HASH, line==null?null:HASH);
    }
    private static CoreRecord.Line line(int code) { return new CoreRecord.Line(code,0,HASH); }
    private static Ans104DataItem sign(CoreRecord c, List<Ans104DataItem.Tag> tags) {
        return CoreContentTransport.sign(c.toBytes(), tags, SEED);
    }
    private static void rejectTags(CoreRecord c, List<Ans104DataItem.Tag> tags) {
        var i = sign(c,tags); bad(() -> CoreContentTransport.verifyCore(i,OWNER,i.id32(),NOW), "signed bad tags " + tags);
    }
    private static Ans104DataItem.Tag tag(String name,String value) { return new Ans104DataItem.Tag(name,value); }
    private static void checkBodies() throws Exception {
        var header = HeaderBody.forCoreContent("Alice@shine", OWNER);
        testBody(0,HEADER_COMPAT,header,null,0);
        ok(header.license.equals(HeaderBody.DEFAULT_LICENSE) && header.accountType == HeaderBody.PRIMARY,"canonical HEADER 1.0");
        for (String license : new String[]{"", "CC0-1.0", "CC-BY-NC-4.0", "Лицензия 🌞", "x".repeat(300)}) {
            var h = HeaderBody.identity("Alice@shine", OWNER, license, HeaderBody.PRIMARY, List.of());
            var c = new ContentRecord(0,0,HeaderBody.VER,h.toBytes());
            var parsed = (HeaderBody) parseSemantic(c);
            ok(license.equals(parsed.license), "arbitrary license");
            eq(h.toBytes(), parsed.toBytes(), "HEADER 1.0 roundtrip");
            eq(ContentBodyParser.parseForCreate(core(0,null,c,HASH),c).toBytes(), h.toBytes(), "HEADER 1.0 create");
            var signed = CoreContentTransport.createPair(ZERO,0,NOW,c,null,ZERO,null,SEED);
            var pair = BchBlockEntry.fromCoreContent(CoreContentContainer.pack(signed.core(),signed.content()));
            ok(license.equals(((HeaderBody)pair.body).license), "signed HEADER 1.0 pair");
            eq(pair.getContentRecord().bodyBytes(), h.toBytes(), "signed HEADER 1.0 exact bytes");
            bad(() -> parseSemantic(new ContentRecord(0,0,HeaderBody.VER,Arrays.copyOf(h.toBytes(),h.toBytes().length-1))), "truncated HEADER 1.0");
        }
        bad(() -> HeaderBody.identity("Alice",OWNER,"x".repeat(65536),HeaderBody.PRIMARY,List.of()), "license too long");
        byte[] invalidUtf8 = HeaderBody.identity("Alice",OWNER,"x",HeaderBody.PRIMARY,List.of()).toBytes();
        invalidUtf8[16] = (byte)0xff;
        bad(() -> parseSemantic(new ContentRecord(0,0,HeaderBody.VER,invalidUtf8)), "invalid license UTF8");
        for (int type : new int[]{0,1,2,3,4}) {
            for (List<String> prev : type != 1 ? List.of(List.<String>of()) : List.of(List.<String>of(), List.of("Bob@free", "Old@shine"), java.util.stream.IntStream.range(0,10).mapToObj(n -> "old"+n+"@free").toList())) {
                var h = HeaderBody.identity("Alice@shine",OWNER,"Лицензия",type,prev);
                var c = new ContentRecord(0,0,HeaderBody.VER,h.toBytes());
                var parsed = (HeaderBody) parseSemantic(c);
                ok(parsed.accountType == type && parsed.previousAccounts.equals(prev) && parsed.license.equals("Лицензия"), "HEADER 1.0 role and predecessors");
                eq(parsed.toBytes(), h.toBytes(), "HEADER 1.0 byte roundtrip");
                eq(ContentBodyParser.parseForCreate(core(0,null,c,HASH),c).toBytes(),h.toBytes(),"HEADER 1.0 create");
                var signed = CoreContentTransport.createPair(ZERO,0,NOW,c,null,ZERO,null,SEED);
            var pair = BchBlockEntry.fromCoreContent(CoreContentContainer.pack(signed.core(),signed.content()));
                ok(((HeaderBody)pair.body).previousAccounts.equals(prev),"signed HEADER 1.0 pair");
                for(int n=0;n<h.toBytes().length;n++) {
                    byte[] cut=Arrays.copyOf(h.toBytes(),n);
                    bad(()->parseSemantic(new ContentRecord(0,0,HeaderBody.VER,cut)),"truncated HEADER 1.0");
                }
            }
        }
        bad(()->HeaderBody.identity("Alice@shine",OWNER,"",5,List.of()),"unknown type");
        bad(()->HeaderBody.identity("Alice@shine",OWNER,"",0,List.of("Bob@free")),"alternative predecessor");
        for (int type : new int[]{2,3,4}) bad(()->HeaderBody.identity("Alice@shine",OWNER,"",type,List.of("Bob@free")),"technical predecessor");
        bad(()->HeaderBody.identity("Alice@shine",OWNER,"",1,List.of("alice@shine")),"self predecessor");
        bad(()->HeaderBody.identity("Alice@shine",OWNER,"",1,List.of("Bob@free","bob@free")),"duplicate predecessor");
        bad(()->HeaderBody.identity("Alice@shine",OWNER,"",1,List.of("Bob,old")),"comma in predecessor");
        bad(()->HeaderBody.identity("Alice@shine",OWNER,"",1,java.util.stream.IntStream.range(0,11).mapToObj(n->"old"+n+"@free").toList()),"eleven predecessors");
        byte[] invalidRole = HeaderBody.identity("Alice@shine",OWNER,"",0,List.of()).toBytes();
        invalidRole[6+"Alice@shine".length()] = 5;
        bad(()->parseSemantic(new ContentRecord(0,0,HeaderBody.VER,invalidRole)),"invalid parsed role");
        var create=new CreateChannelContentBody("Новости","Описание",(short)1,(short)1);
        testBody(0,TECH_CREATE_CHANNEL,create,line(CoreRecord.TECH),1);
        eq(create.toBytes(),Arrays.copyOfRange(new CreateChannelBody(0,0,HASH,1,"Новости","Описание",(short)1,(short)1).toBytes(),44,
                new CreateChannelBody(0,0,HASH,1,"Новости","Описание",(short)1,(short)1).toBytes().length),"CREATE_CHANNEL prefix removed");
        var fork=new ForkContentBody(OWNER,0,HASH,123,1,HASH,234,1,1,"rotate");
        testBody(0,TECH_FORK,fork,line(CoreRecord.TECH),2);
        var oldFork=new ForkBody(0,0,HASH,1,OWNER,0,HASH,123,1,HASH,234,1,1,"rotate");
        eq(fork.toBytes(),Arrays.copyOfRange(oldFork.toBytes(),44,oldFork.toBytes().length),"FORK prefix removed");
        for(short s:new short[]{TEXT_POST,TEXT_EDIT_POST,TEXT_REPOST,TEXT_CHANNEL_META,TEXT_CHANNEL_DELETE,TEXT_ENTRYPOINT,TEXT_EXERCISE,TEXT_SERVICE,TEXT_COURSE}) {
            boolean edit=s==TEXT_EDIT_POST, repost=s==TEXT_REPOST, target=edit||repost;
            String msg=s==TEXT_CHANNEL_DELETE?"": "Тест 🌞";
            var body=new TextLineContentBody(s,repost?"Bob":null,repost?1:null,target?0:null,target?HASH:null,msg);
            testBody(1,s,body,line(0),2);
            var legacy=new TextLineBody(0,0,HASH,1,s,repost?"Bob":null,repost?1:null,target?0:null,target?HASH:null,msg);
            eq(body.toBytes(),Arrays.copyOfRange(legacy.toBytes(),44,legacy.toBytes().length),"TEXT prefix removed " + s);
            bad(() -> parseSemantic(new ContentRecord(1,s,1,legacy.toBytes())),"old text prefix");
        }
        testBody(1,TEXT_REPLY,new TextReplyBody(TEXT_REPLY,"Bob",1,0,HASH,"ответ"),null,2);
        testBody(1,TEXT_EDIT_REPLY,new TextReplyBody(TEXT_EDIT_REPLY,null,null,0,HASH,""),null,2);
        testBody(1,TEXT_RATING,new TextRatingBody("Bob",1,0,HASH,"rating"),null,2);
        for(short s: new short[]{REACTION_LIKE,REACTION_UNLIKE}) testBody(2,s,new ReactionBody(s,"Bob",1,0,HASH),null,2);
        for(var field: MsgSubType.class.getFields()) {
            if(field.getName().startsWith("CONNECTION_")) {
                short s=field.getShort(null);
                var body=new ConnectionContentBody(s,"Bob",1,0,HASH);
                testBody(3,s,body,line(CoreRecord.CONNECTION),2);
                var legacy=new ConnectionBody(0,HASH,1,s,"Bob",1,0,HASH);
                eq(body.toBytes(),Arrays.copyOfRange(legacy.toBytes(),40,legacy.toBytes().length),"CONNECTION prefix removed " + s);
            }
            if(field.getName().startsWith("STATUS_")) {
                short s=field.getShort(null);
                testBody(5,s,new StatusActionBody(s,"Bob",1,0,HASH,""),null,2);
            }
        }
        var profile=new UserParamContentBody("name","Алиса");
        testBody(4,USER_PARAM_TEXT_TEXT,profile,line(CoreRecord.PROFILE),2);
        var oldProfile=new UserParamBody(0,HASH,1,"name","Алиса");
        eq(profile.toBytes(),Arrays.copyOfRange(oldProfile.toBytes(),40,oldProfile.toBytes().length),"PROFILE prefix removed");
        bad(() -> parseSemantic(new ContentRecord(4,1,1,oldProfile.toBytes())),"old profile prefix");
        bad(() -> parseSemantic(new ContentRecord(0,1,1,new byte[]{1,(byte)0xff,0,0,0,1,0,1})),"invalid channel UTF-8");
        bad(() -> parseSemantic(new ContentRecord(1,TEXT_POST,1,new byte[]{0,1,(byte)0xff})),"invalid text UTF-8");
        bad(() -> parseSemantic(new ContentRecord(65535,65535,1,new byte[0])),"unknown type");
        bad(() -> parseSemantic(new ContentRecord(1,TEXT_POST,2,new byte[0])),"unknown version");
        var shortName=new ContentRecord(0,1,1,new byte[]{1,'x',0,0,0,1,0,1});
        var cc=core(1,line(CoreRecord.TECH),shortName,HASH);
        ok(ContentBodyParser.parseForCore(cc,shortName) instanceof CreateChannelBody,"existing short name can be read");
        bad(() -> ContentBodyParser.parseForCreate(cc,shortName),"new short name rejected");
    }
    // Для негативных тестов semantic parser строим корректный CORE вокруг испорченного тела.
    private static BodyRecord parseSemantic(ContentRecord c) {
        boolean header = c.type()==0 && c.subType()==HEADER_COMPAT;
        CoreRecord.Line l = switch(c.type()) {
            case 0 -> header ? null : line(CoreRecord.TECH);
            case 1 -> ContentBodyParser.isChannelText(c.subType()) ? line(0) : null;
            case 3 -> line(CoreRecord.CONNECTION);
            case 4 -> line(CoreRecord.PROFILE);
            default -> null;
        };
        return ContentBodyParser.parseForCore(core(header?0:2,l,c,HASH),c);
    }
    private static void testBody(int t, short s, BodyRecord body, CoreRecord.Line line, int n) {
        byte[] raw=body.toBytes(); var content=new ContentRecord(t,s,(body instanceof HeaderBody ? HeaderBody.VER : 1),raw); var c=core(n,line,content,HASH);
        eq(ContentBodyParser.parseForCreate(c,content).toBytes(),raw,"roundtrip " + t + "/" + s);
        for(int len=0;len<raw.length;len++) {
            byte[] truncated=Arrays.copyOf(raw,len);
            bad(() -> parseSemantic(new ContentRecord(t,s,(body instanceof HeaderBody ? HeaderBody.VER : 1),truncated)),"truncated " + t + "/" + s + " len=" + len);
        }
        bad(() -> parseSemantic(new ContentRecord(t,s,(body instanceof HeaderBody ? HeaderBody.VER : 1),Arrays.copyOf(raw,raw.length+1))),"body trailing bytes");
        if(n==0) bad(() -> ContentBodyParser.parseForCore(core(1,null,content,HASH),content),"HEADER outside genesis");
        else bad(() -> ContentBodyParser.parseForCore(core(n,line==null?line(0):null,content,HASH),content),"wrong line presence");
        if(line!=null) {
            int wrong=line.lineCode()==0?CoreRecord.PROFILE:0;
            bad(() -> ContentBodyParser.parseForCore(core(n,line(wrong),content,HASH),content),"wrong line class");
        }
    }
    private static void checkBinaryAndTransport() {
        var data=new ContentRecord(1,TEXT_POST,1,new byte[]{0,1,65});
        var signed=CoreContentTransport.createPair(HASH,1,NOW,data,line(0),HASH,HASH,SEED);
        var core=CoreContentTransport.verifyCore(signed.core(),OWNER,signed.core().id32(),NOW);
        byte[] raw=core.toBytes();
        ok(raw.length==278 && raw[1]==1,"variant");
        for(int i:new int[]{0,1,34,46,118}){
            byte[] copy=raw.clone(); copy[i]^=2;
            var changed=CoreContentTransport.sign(copy,signed.core().tags(),SEED);
            bad(()->CoreContentTransport.verifyCore(changed,OWNER,changed.id32(),NOW),"inner signature / format");
        }
        byte[] moved=raw.clone(); moved[182]^=1;
        eq(CoreRecord.parse(moved).coreHash32(),core.coreHash32(),"address independence");
        for(int i:new int[]{7,10}){
            byte[] copy=signed.content().data();copy[i]^=1;
            bad(()->CoreContentTransport.verifyPayload(core,copy),"data body or backlink");
        }
        var tags=new ArrayList<>(signed.core().tags()); tags.add(tag("n","1"));
        rejectTags(core,tags);
        bad(()->CoreRecord.parse(new byte[149]),"legacy");
        bad(()->ContentRecord.parse(new byte[38]),"short data");
        bad(()->core.checkTimestamp(NOW-61),"clock");
        ok(ShineProtocolTags.registrationTags("Example@free").equals(List.of(tag("App",ShineProtocolTags.CORE_NAMESPACE),tag("t","reg"),tag("Login","example@free"))),"registration");
    }
    private static byte[] replaceRawTags(Ans104DataItem item, byte[] rawTags) {
        // Тестовые оболочки без target/anchor: tags_size расположен по смещению 108.
        byte[] old = item.rawBytes(), data = item.data();
        byte[] result = Arrays.copyOf(old, 116 + rawTags.length + data.length);
        ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN).putLong(108, rawTags.length);
        System.arraycopy(rawTags,0,result,116,rawTags.length);
        System.arraycopy(data,0,result,116+rawTags.length,data.length);
        return result;
    }
    private static void checkRawTagSignatures() {
        var original = CoreContentTransport.sign(new byte[]{7},List.of(tag("App","test5570")),SEED);
        byte[] raw = original.rawTags();
        // Эквивалентный Avro-массив с отрицательным count и явным размером блока.
        byte[] alternative = new byte[raw.length+1];
        alternative[0]=1; // zigzag(-1)
        alternative[1]=(byte)((raw.length-2)*2);
        System.arraycopy(raw,1,alternative,2,raw.length-1);
        byte[] replaced=replaceRawTags(original,alternative);
        var changed = new Ans104DataItem(replaced);
        ok(changed.tags().equals(original.tags()),"same decoded tags");
        ok(!changed.verifySignature(),"modified raw tags must invalidate original signature");
        ok(!Arrays.equals(changed.signingMessage(),original.signingMessage()),"raw encoding is part of deep hash");
        byte[] sig=Ed25519Util.sign(changed.signingMessage(),SEED);
        System.arraycopy(sig,0,replaced,2,64);
        ok(new Ans104DataItem(replaced).verifySignature(),"genuinely signed alternative Avro encoding");
        byte[] wrongSize=alternative.clone(); wrongSize[1]-=2;
        bad(() -> new Ans104DataItem(replaceRawTags(original,wrongSize)),"wrong Avro block size");
        bad(() -> new Ans104DataItem(replaceRawTags(original,Arrays.copyOf(raw,raw.length-1))),"missing Avro terminator");
        byte[] invalidUtf8=raw.clone(); invalidUtf8[2]=(byte)0xff;
        bad(() -> new Ans104DataItem(replaceRawTags(original,invalidUtf8)),"invalid UTF-8 in tags");
        var empty=CoreContentTransport.sign(new byte[]{7},List.of(),SEED);
        byte[] emptyRaw=replaceRawTags(empty,new byte[0]);
        var unsigned=new Ans104DataItem(emptyRaw);
        ok(!unsigned.verifySignature(),"zero-length Avro differs from encoded empty array");
        System.arraycopy(Ed25519Util.sign(unsigned.signingMessage(),SEED),0,emptyRaw,2,64);
        ok(new Ans104DataItem(emptyRaw).verifySignature(),"signed zero-length tag section");
    }
    private static Path vectorsPath() {
        for(Path p=Path.of("").toAbsolutePath();p!=null;p=p.getParent()) {
            Path f=p.resolve("docs/Blockchain/vectors/core-data-v1.b64"); if(Files.isRegularFile(f))return f;
        }
        throw new IllegalStateException("Не найдены golden vectors");
    }
    private static void checkContainer() throws Exception {
        byte[] prevHash=ZERO,prevId=ZERO;
        int n=0;
        for(var row:Files.readAllLines(vectorsPath())){
            byte[] raw=Base64.getDecoder().decode(row);
            var parts=CoreContentContainer.unpack(raw);
            var ci=parts.core(); var pi=parts.content();
            var c=CoreRecord.parse(ci.data());
            eq(c.prevCoreHash32(),prevHash,"previous hash");
            eq(c.prevCoreId32(),prevId,"previous ID");
            var copy=CoreContentTransport.createPair(prevHash,n++,c.timestamp(),ContentRecord.parse(pi.data()),c.line(),prevId,c.prevLineCoreId32(),SEED);
            eq(CoreContentContainer.pack(copy.core(),copy.content()),raw,"JS -> Java");
            prevHash=c.coreHash32();prevId=ci.id32();
            var entry=BchBlockEntry.fromCoreContent(raw);
            ok(entry.isCoreContent(),"pair entry");
            eq(entry.toBytes(),raw,"container byte-identical");
            eq(entry.getFrameBytes(),ci.data(),"CORE payload");
            eq(entry.getHash32(),c.coreHash32(),"CORE hash");
            eq(entry.getDataItemId32(),ci.id32(),"CORE ID");
            eq(entry.getContentDataItem().rawBytes(),pi.rawBytes(),"signed CONTENT");
            eq(entry.body.toBytes(),entry.getContentRecord().bodyBytes(),"concrete body roundtrip");
            ok(entry.back32Hash32==null,"no back32");
            ok(BchCryptoVerifier.verifyBlock(entry,OWNER),"pair authorized");
            ok(!BchCryptoVerifier.verifyBlock(entry,new byte[32]),"wrong owner");
            try { entry.getDataItem(); throw new AssertionError("legacy accessor must refuse pair"); }
            catch (IllegalStateException expected) { count++; }
            if(entry.body instanceof BodyHasLine l) {
                int signed=entry.getCoreRecord().line().lineCode();
                ok(l.lineCode()==(LineIndex.isChannel(signed)?signed:0),"internal line mapping");
                ok(l.lineSeq()==BodyHasLine.UNRESOLVED_SEQUENCE,"no fabricated sequence");
                eq(l.prevLineBlockHash32(),entry.getCoreRecord().line().prevLineCoreHash32(),"previous line hash");
            }
            byte[] badLen=raw.clone(); ByteBuffer.wrap(badLen).putInt(-1);
            bad(()->BchBlockEntry.fromCoreContent(badLen),"unsigned length overflow");
            bad(()->BchBlockEntry.fromCoreContent(Arrays.copyOf(raw,4+ci.rawBytes().length)),"missing CONTENT");
            bad(()->BchBlockEntry.fromCoreContent(Arrays.copyOf(raw,raw.length-1)),"truncated CONTENT");
            bad(()->BchBlockEntry.fromCoreContent(Arrays.copyOf(raw,raw.length+1)),"extra CONTENT byte");
            byte[] changed=raw.clone(); changed[4+2]^=1;
            bad(()->BchBlockEntry.fromCoreContent(changed),"CORE signature tamper");
            byte[] changedContent=raw.clone(); changedContent[4+ci.rawBytes().length+2]^=1;
            bad(()->BchBlockEntry.fromCoreContent(changedContent),"CONTENT signature tamper");
        }
        bad(()->BchBlockEntry.fromCoreContent(new byte[CoreContentContainer.MAX_CONTAINER_BYTES+1]),"oversize");
    }
    public static int runAll() throws Exception { count=0; checkContainer(); checkBinaryAndTransport(); checkRawTagSignatures(); checkBodies(); return count; }
    public static void main(String[] args) throws Exception { System.out.println("Stage A assertions passed: " + runAll()); }
}
