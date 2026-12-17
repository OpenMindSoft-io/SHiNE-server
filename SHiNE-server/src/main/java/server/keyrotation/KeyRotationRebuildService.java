package server.keyrotation;

import blockchain.BchBlockEntry;
import org.slf4j.Logger;import org.slf4j.LoggerFactory;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler;
import server.logic.ws_protocol.JSON.handlers.blockchain.Net_AddBlock_Handler_utils.BlockchainLocks;
import server.sync.BlockchainResyncGuard;
import shine.db.DbController;
import shine.db.dao.*;
import shine.db.entities.*;
import java.sql.*;import java.util.*;import java.util.concurrent.locks.ReentrantLock;

/** Deterministic segmented-fork rebuild: stage canonical raw blocks, clear projections, replay oldest->newest. */
public final class KeyRotationRebuildService {
 private static final Logger log=LoggerFactory.getLogger(KeyRotationRebuildService.class);
 private final KeyRotationSessionsDAO rotations=KeyRotationSessionsDAO.getInstance();
 private final KeyRotationCandidateBlocksDAO candidates=KeyRotationCandidateBlocksDAO.getInstance();
 private final BlockchainResyncCleanupDAO cleanup=BlockchainResyncCleanupDAO.getInstance();
 private final BlockchainStateDAO states=BlockchainStateDAO.getInstance();
 private final SolanaUserPdaCurrentDAO users=SolanaUserPdaCurrentDAO.getInstance();
 private final CanonicalChainResolver canonical=CanonicalChainResolver.getInstance();
 private final BlockchainForkSegmentsDAO segments=BlockchainForkSegmentsDAO.getInstance();
 private final Net_AddBlock_Handler addBlock=new Net_AddBlock_Handler();

 public int runReady(int limit){int processed=0;try{for(var s:rotations.listByStatus(KeyRotationStatus.PDA_ROTATED,limit))if(tryRebuild(s))processed++;for(var s:rotations.listByStatus(KeyRotationStatus.REBUILDING_SERVER,Math.max(1,limit-processed)))if(tryRebuild(s))processed++;}catch(Exception e){log.warn("Key rotation rebuild scan failed",e);}return processed;}
 public boolean tryRebuild(KeyRotationSessionEntry session){if(session==null)return false;try{var cur=rotations.getById(session.getId());if(cur==null)return false;if(cur.getStatus()==KeyRotationStatus.PDA_ROTATED)cur=rotations.transition(cur.getId(),KeyRotationStatus.PDA_ROTATED,KeyRotationStatus.REBUILDING_SERVER);if(cur.getStatus()!=KeyRotationStatus.REBUILDING_SERVER)return false;rebuild(cur);rotations.clearError(cur.getId());rotations.transition(cur.getId(),KeyRotationStatus.REBUILDING_SERVER,KeyRotationStatus.WALLET_MIGRATION);log.info("Segmented key rotation rebuild complete: login={} {} -> {}",cur.getLogin(),cur.getSourceBlockchainName(),cur.getCandidateBlockchainName());return true;}catch(Exception e){try{rotations.recordError(session.getId(),"REBUILDING_SERVER: "+safeMessage(e));}catch(Exception ignored){}log.warn("Key rotation rebuild failed: id={} login={}",session.getId(),session.getLogin(),e);return false;}}

 private void rebuild(KeyRotationSessionEntry s)throws Exception{
  verifyCurrentPda(s); List<KeyRotationCandidateBlockEntry> cb;try(Connection c=DbController.getInstance().getConnection()){cb=candidates.listBySession(c,s.getId());}
  if(cb.size()!=1||s.getProgressTotal()!=1)throw new IllegalStateException("segmented rotation requires exactly one TECH_FORK");
  if(cb.get(0).isArweavePublishPending())throw new IllegalStateException("TECH_FORK is not published");
  String source=s.getSourceBlockchainName(),target=s.getCandidateBlockchainName();
  ReentrantLock first=BlockchainLocks.lockFor(source.compareTo(target)<=0?source:target),second=BlockchainLocks.lockFor(source.compareTo(target)<=0?target:source);first.lock();second.lock();boolean sg=false,tg=false;
  try{sg=BlockchainResyncGuard.tryBegin(source);tg=BlockchainResyncGuard.tryBegin(target);if(!sg||!tg)throw new IllegalStateException("another resync/rebuild is active");
   // Crash-safe invariant: staging is the durable immutable source for this rebuild.
   // If it already exists, a previous attempt may have crashed at ANY point after staging.
   // Therefore every retry deliberately repeats cleanup + segment registration + replay from #0.
   if(!hasStaging(s.getId())) stageCanonical(s,cb.get(0));
   validateStaging(s);
   cleanup.cleanupLoginForCanonicalReplay(s.getLogin());
   registerCandidateSegment(s);
   replayStaging(s);
   cleanup.finalizeCanonicalReplay(s.getLogin());
   verifyReplayResult(s,cb.get(0));
   clearStaging(s.getId());
  }finally{if(tg)BlockchainResyncGuard.end(target);if(sg)BlockchainResyncGuard.end(source);second.unlock();first.unlock();}
 }

 private boolean hasStaging(long id)throws SQLException{try(Connection c=DbController.getInstance().getConnection();PreparedStatement ps=c.prepareStatement("SELECT 1 FROM key_rotation_rebuild_staging WHERE rotation_session_id=? LIMIT 1")){ps.setLong(1,id);try(ResultSet rs=ps.executeQuery()){return rs.next();}}}
 private void stageCanonical(KeyRotationSessionEntry s,KeyRotationCandidateBlockEntry tech)throws Exception{
  try(Connection c=DbController.getInstance().getConnection()){boolean ac=c.getAutoCommit();c.setAutoCommit(false);try{
   try(PreparedStatement d=c.prepareStatement("DELETE FROM key_rotation_rebuild_staging WHERE rotation_session_id=?")){d.setLong(1,s.getId());d.executeUpdate();}
   String ins="INSERT INTO key_rotation_rebuild_staging(rotation_session_id,logical_block_number,physical_fork_number,blockchain_key,block_bytes,block_hash) VALUES(?,?,?,?,?,?)";
   try(PreparedStatement ps=c.prepareStatement(ins)){
    for(int n=0;n<=s.getForkFromBlock();n++){BlockEntry e=canonical.getBlock(c,s.getSourceBlockchainName(),n);if(e==null)throw new IllegalStateException("canonical block missing #"+n);BchBlockEntry b=BchBlockEntry.fromCoreContent(e.getBlockBytes());ps.setLong(1,s.getId());ps.setInt(2,n);ps.setInt(3,e.getForkNumber());ps.setString(4,Base64.getEncoder().encodeToString(b.getOwner32()));ps.setBytes(5,e.getBlockBytes());ps.setBytes(6,e.getBlockHash());ps.addBatch();}
    BchBlockEntry b=BchBlockEntry.fromCoreContent(tech.getBlockBytes());ps.setLong(1,s.getId());ps.setInt(2,b.blockNumber);ps.setInt(3,forkOf(s.getCandidateBlockchainName()));ps.setString(4,s.getNewBlockchainKey());ps.setBytes(5,tech.getBlockBytes());ps.setBytes(6,tech.getBlockHash());ps.addBatch();ps.executeBatch();
   }c.commit();}catch(Exception e){c.rollback();throw e;}finally{c.setAutoCommit(ac);}}
 }
 private void registerCandidateSegment(KeyRotationSessionEntry s)throws Exception{try(Connection c=DbController.getInstance().getConnection()){segments.upsert(c,new BlockchainForkSegmentsDAO.Segment(s.getLogin(),forkOf(s.getCandidateBlockchainName()),forkOf(s.getSourceBlockchainName()),s.getForkFromBlock(),s.getForkFromHash(),s.getForkFromBlock()+1,System.currentTimeMillis()));}}
 private void replayStaging(KeyRotationSessionEntry s)throws Exception{
  long cumulative=0;int currentFork=-1;int prevNumber=-1;byte[] prevHash=null;
  try(Connection c=DbController.getInstance().getConnection();PreparedStatement ps=c.prepareStatement("SELECT logical_block_number,physical_fork_number,blockchain_key,block_bytes,block_hash FROM key_rotation_rebuild_staging WHERE rotation_session_id=? ORDER BY logical_block_number ASC")){ps.setLong(1,s.getId());try(ResultSet rs=ps.executeQuery()){while(rs.next()){
   int n=rs.getInt(1),f=rs.getInt(2);String key=rs.getString(3);byte[] raw=rs.getBytes(4),hash=rs.getBytes(5);String bch=s.getLogin()+"-"+String.format("%03d",f);
   if(f!=currentFork){SolanaUserPdaCurrentEntry forkOwner=users.getByBlockchainName(bch);long limit=forkOwner==null?0L:forkOwner.getPaidLimitBytes();BlockchainStateEntry st=new BlockchainStateEntry();st.setBlockchainName(bch);st.setLogin(s.getLogin());st.setBlockchainKey(key);st.setSizeLimit(limit);st.setFileSizeBytes(cumulative);st.setLastBlockNumber(prevNumber);st.setLastBlockHash(prevHash);st.setUpdatedAtMs(System.currentTimeMillis());states.insertIfMissing(st);currentFork=f;}
   String target=bch;BlockchainResyncGuard.withBypass(target,()->{Net_AddBlock_Handler.ArweaveImportResult r=addBlock.addBlockFromReplay(target,raw);if(!r.ok())throw new IllegalStateException("canonical replay rejected #"+n+": "+r.reasonCode());});
   cumulative+=raw.length;prevNumber=n;prevHash=hash;
  }}}
 }

 private void validateStaging(KeyRotationSessionEntry s)throws Exception{
  int expected=0,last=-1;byte[] previousHash=null;
  try(Connection c=DbController.getInstance().getConnection();PreparedStatement ps=c.prepareStatement("SELECT logical_block_number,block_bytes,block_hash FROM key_rotation_rebuild_staging WHERE rotation_session_id=? ORDER BY logical_block_number ASC")){
   ps.setLong(1,s.getId());try(ResultSet rs=ps.executeQuery()){while(rs.next()){int n=rs.getInt(1);byte[] raw=rs.getBytes(2),hash=rs.getBytes(3);if(n!=expected)throw new IllegalStateException("rebuild staging gap: expected #"+expected+" got #"+n);BchBlockEntry b=BchBlockEntry.fromCoreContent(raw);if(b.blockNumber!=n)throw new IllegalStateException("rebuild staging block number mismatch #"+n);if(n==0 && !(b.body instanceof blockchain.body.HeaderBody))throw new IllegalStateException("canonical history must start with HEADER #0");if(n>0 && (previousHash==null||!Arrays.equals(b.prevHash32,previousHash)))throw new IllegalStateException("rebuild staging prevHash mismatch #"+n);if(hash==null||hash.length!=32||!Arrays.equals(hash,b.getHash32()))throw new IllegalStateException("rebuild staging hash mismatch #"+n);previousHash=hash;last=n;expected++;}}
  }
  int expectedTip=s.getForkFromBlock()+1;if(last!=expectedTip)throw new IllegalStateException("rebuild staging tip mismatch: expected #"+expectedTip+" got #"+last);
 }

 private void verifyReplayResult(KeyRotationSessionEntry s,KeyRotationCandidateBlockEntry tech)throws Exception{
  BlockchainStateEntry st=states.getByBlockchainName(s.getCandidateBlockchainName());if(st==null)throw new IllegalStateException("candidate blockchain state missing after replay");
  BchBlockEntry b=BchBlockEntry.fromCoreContent(tech.getBlockBytes());
  if(st.getLastBlockNumber()!=b.blockNumber)throw new IllegalStateException("replay tip number mismatch");
  if(st.getLastBlockHash()==null||!Arrays.equals(st.getLastBlockHash(),b.getHash32()))throw new IllegalStateException("replay tip hash mismatch");
  BlockEntry zero=canonical.getBlock(s.getCandidateBlockchainName(),0);if(zero==null){throw new IllegalStateException("canonical HEADER #0 missing after replay");}
  BchBlockEntry header=BchBlockEntry.fromCoreContent(zero.getBlockBytes());if(!(header.body instanceof blockchain.body.HeaderBody))throw new IllegalStateException("canonical block #0 is not HEADER");
 }

 private void clearStaging(long id)throws SQLException{try(Connection c=DbController.getInstance().getConnection();PreparedStatement ps=c.prepareStatement("DELETE FROM key_rotation_rebuild_staging WHERE rotation_session_id=?")){ps.setLong(1,id);ps.executeUpdate();}}
 private void verifyCurrentPda(KeyRotationSessionEntry s)throws Exception{var u=users.getByLogin(s.getLogin());if(u==null)throw new IllegalStateException("current PDA not found");if(!s.getCandidateBlockchainName().equals(u.getBlockchainName()))throw new IllegalStateException("current PDA blockchainName mismatch");if(!s.getNewBlockchainKey().equals(u.getBlockchainKey()))throw new IllegalStateException("current PDA blockchain key mismatch");}
 private static int forkOf(String n){int d=n.lastIndexOf('-');return Integer.parseInt(n.substring(d+1));}
 private static String safeMessage(Throwable t){String v=t==null?"unknown":String.valueOf(t.getMessage());return v.length()>1000?v.substring(0,1000):v;}
}
