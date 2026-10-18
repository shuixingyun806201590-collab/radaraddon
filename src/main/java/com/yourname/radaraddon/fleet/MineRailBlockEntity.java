package com.yourname.radaraddon.fleet;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import com.yourname.radaraddon.vs2.*;

/** Loaded-only incremental chain lookup; inventory stays in the actual modules throughout animation. */
public final class MineRailBlockEntity extends BlockEntity {
 private boolean loaded,powered;
 private UUID owner;
 private BlockPos lease,seek;
 private int phase=-1;
 private long cycle;
 private int[] stations=new int[0];
 private int feedTicks,releasedId=-1;
 private UUID releasedUuid;
 private boolean completed;
 private com.yourname.radaraddon.deadlystrike.DsQueuedWeapon aiRequest;
 private boolean cancelAiOnLoad;
 private String aiTeam="";
 private int aiLine;
 private BlockPos visualLease;
 private final MineRailVisualState visual=new MineRailVisualState();
 private final List<BlockPos> chain=new ArrayList<>();
 public MineRailBlockEntity(BlockPos p,BlockState s){super(FleetRegistry.MINE_RAIL_BE.get(),p,s);}
 public boolean loaded(){return loaded;}
 public int phase(){return phase;}
 public Direction facing(){return getBlockState().getValue(MineRailBlock.FACING);}
 public MineRailKind kind(){return ((MineRailBlock)getBlockState().getBlock()).kind;}
 public boolean busy(){
  if(phase!=-1)return true;
  if(lease==null)return false;
  if(level==null||!level.hasChunkAt(lease))return true;
  if(level.getBlockEntity(lease) instanceof MineRailBlockEntity r&&r.phase>=0)return true;
  lease=null;setChanged();return false;
 }
 public boolean reload(UUID who){if(loaded||busy())return false;loaded=true;owner=who;changed();return true;}
 public void redstone(boolean now){if(now&&!powered&&!busy())seek=worldPosition;powered=now;setChanged();}
 private MineRailBlockEntity at(BlockPos p){
  if(level==null||!level.hasChunkAt(p))return null;
  if(level.getBlockEntity(p) instanceof MineRailBlockEntity b&&b.facing()==facing())return b;return null;
 }
 private void changed(){setChanged();if(level!=null&&!level.isClientSide)level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);}
 private void request(){if(kind()!=MineRailKind.RELEASE||busy())return;phase=-2;completed=false;stations=new int[0];chain.clear();chain.add(worldPosition);changed();}
 public boolean requestAi(){if(kind()!=MineRailKind.RELEASE||busy())return false;request();return true;}
 public boolean requestAi(long host,String action,String team,int line){
  if(!(level instanceof ServerLevel server)||!VS2ReflectionHelper.isLiveMinecraftLevel(server)
      ||kind()!=MineRailKind.RELEASE||busy())return false;
  var queued=new com.yourname.radaraddon.deadlystrike.DsQueuedWeapon(server,host,action);
  if(!queued.current(server))return false;
  aiRequest=queued;aiTeam=team==null?"":team;aiLine=line;request();return true;
 }
 /** Observed physical chain stock. An unloaded/incomplete chain is unknown, never empty. */
 public int observedRounds(){
  if(level==null||!VS2ReflectionHelper.isLiveMinecraftLevel(level)||kind()!=MineRailKind.RELEASE)return -1;
  int count=0;BlockPos p=worldPosition;
  for(int i=0;i<64;i++){
   MineRailBlockEntity node=at(p);if(node==null)return -1;
   if(node.loaded)count++;
   if(node.kind()==MineRailKind.REAR)return count;
   p=p.relative(facing().getOpposite());
  }
  return -1;
 }
 public void cancel(){
  if(aiRequest!=null){aiRequest.cancel("rail canceled or invalidated");aiRequest=null;}
  if(level!=null)for(BlockPos p:chain){MineRailBlockEntity b=at(p);if(b!=null&&worldPosition.equals(b.lease)){b.lease=null;b.changed();}}
  phase=-1;seek=null;chain.clear();changed();
 }
 private void lookup(){
  for(int i=0;i<MineRailRules.SCAN_BUDGET&&seek!=null;i++){
   if(!level.hasChunkAt(seek))return;
   MineRailBlockEntity b=at(seek);if(b==null){seek=null;setChanged();return;}
   if(b.kind()==MineRailKind.RELEASE){b.request();seek=null;setChanged();return;}
   seek=seek.relative(facing());setChanged();
  }
 }
 private void scan(){
  for(int i=0;i<MineRailRules.SCAN_BUDGET;i++){
   BlockPos p=chain.get(chain.size()-1).relative(facing().getOpposite());
   if(!level.hasChunkAt(p))return;
   MineRailBlockEntity b=at(p);
   if(b==null||b.kind()==MineRailKind.RELEASE||b.busy()){cancel();return;}
   chain.add(p);setChanged();
   if(b.kind()==MineRailKind.REAR){
    List<MineRailBlockEntity> nodes=nodes();if(nodes==null){cancel();return;}
    // Validate every source before mutating any inventory. There is no detached queue copy.
    int count=0;for(var node:nodes){if(node!=this&&node.busy()){cancel();return;}if(node.loaded)count++;}
    if(count==0){cancel();return;}
    // Keep inventory at its real stations. The visual queue rolls into position instead of teleporting.
    stations=new int[count];int rank=0,maxFeed=0;
    for(int n=0;n<nodes.size();n++)if(nodes.get(n).loaded){stations[rank]=n;maxFeed=Math.max(maxFeed,n-rank);rank++;}
    feedTicks=maxFeed==0?0:20+maxFeed*12;cycle++;releasedId=-1;releasedUuid=null;completed=false;
    for(var node:nodes){node.lease=worldPosition;node.changed();}
    phase=0;changed();return;
   }
  }
 }
 private List<MineRailBlockEntity> nodes(){
  List<MineRailBlockEntity> out=new ArrayList<>();
  for(BlockPos p:chain){MineRailBlockEntity b=at(p);if(b==null)return null;out.add(b);}return out;
 }
 private void animate(ServerLevel server){
  for(BlockPos p:chain)if(!level.hasChunkAt(p))return; // Pause; unknown is not a missing segment.
  List<MineRailBlockEntity> nodes=nodes();
  if(nodes==null||nodes.size()<2||nodes.get(nodes.size()-1).kind()!=MineRailKind.REAR){cancel();return;}
  for(var b:nodes)if(!worldPosition.equals(b.lease)){cancel();return;}
  if(phase==feedTicks+MineRailRules.SPAWN){
   MineRailBlockEntity source=stations.length==0?null:nodes.get(stations[0]);
   if(source==null||!source.loaded){cancel();return;}
   Vec3 local=Vec3.atBottomCenterOf(worldPosition).add(0,1.0533334,0).add(Vec3.atLowerCornerOf(facing().getNormal()).scale(1.0));
   Object ship=VsPhysics.shipAt(level,worldPosition);
   Vec3 point=ship==null?local:VsPhysics.pointToWorld(ship,local,false);
   Vec3 tipLocal=local.add(Vec3.atLowerCornerOf(facing().getNormal()));
   Vec3 tip=ship==null?tipLocal:VsPhysics.pointToWorld(ship,tipLocal,false);
   if(point==null||tip==null||!Double.isFinite(point.lengthSqr())){cancel();return;}
   if(!server.hasChunkAt(BlockPos.containing(point)))return;
   NavalMineEntity mine=FleetRegistry.CONTACT_MINE.get().create(server);
   if(mine==null){cancel();return;}mine.setPos(point.add(0,-mine.bodyOffset(),0));mine.setOwner(source.owner==null?null:server.getPlayerByUUID(source.owner));
   mine.markRailDrop();Vec3 direction=tip.subtract(point).normalize();mine.setYRot((float)Math.toDegrees(Math.atan2(-direction.x,-direction.z)));mine.yRotO=mine.getYRot();mine.setDeltaMovement(direction.scale(.05));
   mine.setXRot((float)Math.toDegrees(Math.atan2(direction.y,direction.horizontalDistance())));mine.xRotO=mine.getXRot();
   com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(mine,worldPosition);
   com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNowBallistic(mine);
   if(!server.noCollision(mine)||!server.addFreshEntity(mine)){cancel();return;}
   releasedId=mine.getId();releasedUuid=mine.getUUID();
   source.loaded=false;source.owner=null;source.changed(); // Only successful authoritative spawn consumes the round.
   if(aiRequest!=null){
    aiRequest.fired(mine);aiRequest=null;
    com.yourname.radaraddon.deadlystrike.v2.DsMineLines.markDrop(aiTeam,aiLine,point.x,point.z);
   }
  }
  phase++;
  if(phase>=feedTicks+MineRailRules.END){
   List<UUID> owners=new ArrayList<>();for(var node:nodes)if(node.loaded)owners.add(node.owner);
   for(int i=0;i<nodes.size();i++){var node=nodes.get(i);node.loaded=i<owners.size();node.owner=node.loaded?owners.get(i):null;}
   completed=true;for(var b:nodes)b.changed();cancel();
  }else changed();
 }
 public static void tick(Level level,BlockPos p,BlockState s,MineRailBlockEntity b){
  if(!(level instanceof ServerLevel server)||!VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
  if(b.cancelAiOnLoad){b.cancelAiOnLoad=false;b.cancel();return;}
  if(b.aiRequest!=null&&!b.aiRequest.current(server)){b.aiRequest.cancel("queue timeout, session ended or safety hold");b.cancel();return;}
  if(b.seek!=null)b.lookup();
  if(b.phase==-2)b.scan();else if(b.phase>=0)b.animate(server);
 }
 /** Client-only presentation; inventories remain authoritative and are never used as animation frames. */
 public MineRailVisualState visualState(){return visual;}
 public void clearVisualLease(){if(lease==null)visualLease=null;}
 public MineRailBlockEntity visualRoot(){
  BlockPos root=lease!=null?lease:visualLease;
  return root==null?this:at(root);
 }
 public boolean hasVisualQueue(float partial){
  return level!=null&&visual.active(level,partial);
 }
 public float visualPhase(float partial){
  MineRailBlockEntity root=visualRoot();
  return root!=null&&root.hasVisualQueue(partial)?root.visual.age()-root.visual.feedTicks():-1;
 }
 @Override protected void saveAdditional(CompoundTag n){
  super.saveAdditional(n);n.putBoolean("Loaded",loaded);n.putBoolean("Powered",powered);n.putInt("Phase",phase);
  n.putBoolean("AiPending",aiRequest!=null);
  if(owner!=null)n.putUUID("Owner",owner);if(lease!=null)n.putLong("Lease",lease.asLong());if(seek!=null)n.putLong("Seek",seek.asLong());
  n.putLongArray("Chain",chain.stream().mapToLong(BlockPos::asLong).toArray());writeVisual(n);
 }
 private void writeVisual(CompoundTag n){
  n.putLong("Cycle",cycle);n.putIntArray("Stations",stations);n.putInt("FeedTicks",feedTicks);n.putBoolean("Completed",completed);
  n.putInt("ReleasedId",releasedId);if(releasedUuid!=null)n.putUUID("ReleasedUuid",releasedUuid);
 }
 @Override public void load(CompoundTag n){
  super.load(n);loaded=n.getBoolean("Loaded");cycle=n.getLong("Cycle");stations=n.getIntArray("Stations");
  feedTicks=Math.max(0,n.getInt("FeedTicks"));completed=n.getBoolean("Completed");releasedId=n.contains("ReleasedId")?n.getInt("ReleasedId"):-1;
  releasedUuid=n.hasUUID("ReleasedUuid")?n.getUUID("ReleasedUuid"):null;
  phase=n.contains("Phase")?Math.max(-2,Math.min(feedTicks+MineRailRules.END-1,n.getInt("Phase"))):-1;
  lease=n.contains("Lease")?BlockPos.of(n.getLong("Lease")):null;if(lease!=null)visualLease=lease;
  if(n.getBoolean("VisualOnly")){
   visual.receive(cycle,stations,feedTicks,phase,n.getLong("PhaseTime"),completed,releasedId,releasedUuid,level);
   return;
  }
  // Never replay an AI command after load. Manual animation checkpoints retain their existing semantics.
  cancelAiOnLoad=n.getBoolean("AiPending");aiRequest=null;
  powered=n.getBoolean("Powered");owner=n.hasUUID("Owner")?n.getUUID("Owner"):null;seek=n.contains("Seek")?BlockPos.of(n.getLong("Seek")):null;
  chain.clear();for(long p:n.getLongArray("Chain"))chain.add(BlockPos.of(p));
  // Older saves have no queue snapshot: cancel safely, leaving every stored round in place.
  if(phase!=-1&&(chain.isEmpty()||!chain.get(0).equals(worldPosition)||stations.length==0))phase=-1;
 }
 @Override public CompoundTag getUpdateTag(){
  CompoundTag n=new CompoundTag();n.putBoolean("VisualOnly",true);n.putLong("PhaseTime",level==null?0:level.getGameTime());
  n.putBoolean("Loaded",loaded);n.putInt("Phase",phase);if(lease!=null)n.putLong("Lease",lease.asLong());writeVisual(n);return n;
 }
 @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
 @Override public AABB getRenderBoundingBox(){
  int reach=stations.length==0?0:stations[stations.length-1];
  return new AABB(worldPosition).expandTowards(Vec3.atLowerCornerOf(facing().getOpposite().getNormal()).scale(reach)).inflate(2);
 }
}
