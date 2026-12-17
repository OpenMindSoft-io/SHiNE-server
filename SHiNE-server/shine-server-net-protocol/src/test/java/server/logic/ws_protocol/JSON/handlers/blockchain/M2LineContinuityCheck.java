package server.logic.ws_protocol.JSON.handlers.blockchain;

import blockchain.*;
import blockchain.body.*;
import shine.db.entities.BlockEntry;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.LineContinuity;
import utils.crypto.Ed25519Util;
import java.util.Arrays;
import java.util.List;
import static blockchain.MsgSubType.*;

/** Автономный тест фактического парсера и вычисления старого индекса по каноническому хвосту. */
public final class M2LineContinuityCheck {
    private static final byte[] SEED = new byte[32], OWNER = Ed25519Util.derivePublicKey(SEED);
    private static final java.util.Map<Integer,byte[]> ids = new java.util.HashMap<>();
    private static int checks;
    private static void ok(boolean b, String msg) { if (!b) throw new AssertionError(msg); checks++; }
    private static BchBlockEntry pair(int n, byte[] prev, int type, int sub, BodyRecord body, CoreRecord.Line line) {
        byte[] bytes = body.toBytes();
        if (body instanceof BodyHasLine) bytes = Arrays.copyOfRange(bytes, type == 3 || type == 4 ? 40 : 44, bytes.length);
        var c = new ContentRecord(type, sub, body instanceof HeaderBody ? HeaderBody.VER : 1, bytes);
        var pair=CoreContentTransport.createPair(prev,n,1700001000L,c,line,n==0?new byte[32]:ids.getOrDefault(n-1,prev),
                line==null?null:ids.getOrDefault(line.prevLineBlockNumber(),line.prevLineCoreHash32()),SEED);
        var content=pair.content(); var item=pair.core();
        ids.put(n,item.id32());
        var core=CoreRecord.parse(item.data());
        var packed = CoreContentContainer.pack(item, content);
        var entry = BchBlockEntry.fromCoreContent(packed);
        ok(Arrays.equals(packed, entry.toBytes()), "original bytes");
        ok(Arrays.equals(item.id32(), entry.getDataItemId32()), "CORE DataItem ID");
        ok(Arrays.equals(core.coreHash32(), entry.getHash32()), "CORE hash");
        ok(BchCryptoVerifier.verifyBlock(entry, OWNER), "authorized owner");
        byte[] wrong = OWNER.clone(); wrong[0] ^= 1;
        ok(!BchCryptoVerifier.verifyBlock(entry, wrong), "wrong owner");
        return entry;
    }
    private static BlockEntry row(BchBlockEntry b, Integer seq) {
        var r = new BlockEntry(); r.setBlockNumber(b.blockNumber); r.setBlockBytes(b.toBytes());
        r.setBlockHash(b.getHash32()); r.setDataItemId(b.getDataItemId32()); r.setThisLineNumber(seq);
        return r;
    }
    private static CoreRecord.Line line(int code, BlockEntry prior) {
        return new CoreRecord.Line(code, prior.getBlockNumber(), prior.getBlockHash());
    }
    private static TextLineBody text(int root, BlockEntry prev, short subtype, Integer target, byte[] targetHash) {
        return new TextLineBody(root, prev.getBlockNumber(), prev.getBlockHash(), 0, subtype, null, null, target, targetHash, "test");
    }
    private static void seq(BchBlockEntry b, int rootNumber, int first, BlockEntry root, BlockEntry tail, int expected) {
        var body = (BodyHasLine)b.body;
        ok(body.lineSeq() == BodyHasLine.UNRESOLVED_SEQUENCE, "no signed ordinal");
        var result = LineContinuity.resolve(body, rootNumber, first, root, tail);
        ok(result.error() == null && result.sequence() == expected, "server ordinal " + result);
    }
    public static void main(String[] args) {
        var h = pair(0,new byte[32],0,HEADER_COMPAT,HeaderBody.forCoreContent("Alice@shine",OWNER),null);
        var root = row(h,null);
        var post = pair(1,h.getHash32(),1,TEXT_POST,text(0,root,TEXT_POST,null,null),line(0,root));
        seq(post,0,0,root,null,0);
        var postRow = row(post,0);
        var create = pair(2,post.getHash32(),0,TECH_CREATE_CHANNEL,
                new CreateChannelBody(0,0,root.getBlockHash(),1,"News","",(short)1,(short)1),line(CoreRecord.TECH,root));
        seq(create,0,1,root,null,1);
        ok(((BodyHasLine)create.body).lineCode()==0, "TECH SQL index");
        var channelRoot = row(create,1);
        var channelPost = pair(3,create.getHash32(),1,TEXT_POST,text(2,channelRoot,TEXT_POST,null,null),line(2,channelRoot));
        seq(channelPost,2,0,channelRoot,null,0);
        var cp = row(channelPost,0);
        var edit = pair(4,channelPost.getHash32(),1,TEXT_EDIT_POST,text(2,cp,TEXT_EDIT_POST,3,cp.getBlockHash()),line(2,cp));
        seq(edit,2,0,channelRoot,cp,1);
        var profile = pair(5,edit.getHash32(),4,USER_PARAM_TEXT_TEXT,new UserParamBody(0,root.getBlockHash(),1,"name","Alice"),line(CoreRecord.PROFILE,root));
        seq(profile,0,1,root,null,1);
        ok(((BodyHasLine)profile.body).lineCode()==0, "PROFILE SQL index");
        var conn = pair(6,profile.getHash32(),3,CONNECTION_FOLLOW,new ConnectionBody(0,root.getBlockHash(),1,CONNECTION_FOLLOW,"Bob",1,0,root.getBlockHash()),line(CoreRecord.CONNECTION,root));
        seq(conn,0,1,root,null,1);
        ok(((BodyHasLine)conn.body).lineCode()==0, "CONNECTION SQL index");
        var reply = pair(7,conn.getHash32(),1,TEXT_REPLY,new TextReplyBody(TEXT_REPLY,"Alice@shine",1,3,cp.getBlockHash(),"reply"),null);
        ok(!(reply.body instanceof BodyHasLine),"reply has no line");
        var like = pair(8,reply.getHash32(),2,REACTION_LIKE,new ReactionBody(REACTION_LIKE,"Alice@shine",1,3,cp.getBlockHash()),null);
        ok(!(like.body instanceof BodyHasLine),"reaction has no line");
        var defaultNext = pair(9,like.getHash32(),1,TEXT_POST,text(0,postRow,TEXT_POST,null,null),line(0,postRow));
        seq(defaultNext,0,0,root,postRow,1);
        var body = (BodyHasLine)defaultNext.body;
        ok("bad_prev_line_number".equals(LineContinuity.resolve(body,0,0,root,null).error()), "wrong tail number");
        var broken = row(post,0); broken.setBlockHash(new byte[32]);
        ok("bad_prev_line_hash".equals(LineContinuity.resolve(body,0,0,root,broken).error()), "wrong tail hash");
        broken.setThisLineNumber(-1);
        ok("bad_line_state".equals(LineContinuity.resolve(body,0,0,root,broken).error()), "unresolved stored ordinal");
        broken.setThisLineNumber(Integer.MAX_VALUE);
        ok("bad_line_state".equals(LineContinuity.resolve(body,0,0,root,broken).error()), "ordinal overflow");
        ok("line_root_not_found".equals(LineContinuity.resolve(body,0,0,null,null).error()), "missing root");
        System.out.println("PASS M2 parser/line-index checks: " + checks + " assertions (no PostgreSQL)");
    }
}
