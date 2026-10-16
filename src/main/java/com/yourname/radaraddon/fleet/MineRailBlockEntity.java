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
 private long visualStamp;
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
 private void request(){if(kind()!=MineRailKind.RELEASE||busy())return;phase=-2;chain.clear();chain.add(worldPosition);changed();}
 public void cancel(){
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
    List<UUID> owners=new ArrayList<>();for(var node:nodes)if(node.loaded)owners.add(node.owner);
    for(int n=0;n<nodes.size();n++){var node=nodes.get(n);node.lease=worldPosition;node.loaded=n<count;node.owner=n<count?owners.get(n):null;node.changed();}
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
  if(phase==MineRailRules.SPAWN){
   if(!loaded){cancel();return;}
   Vec3 local=Vec3.atBottomCenterOf(worldPosition).add(0,1.0533334,0).add(Vec3.atLowerCornerOf(facing().getNormal()).scale(1.0));
   Object ship=VsPhysics.shipAt(level,worldPosition);
   Vec3 point=ship==null?local:VsPhysics.pointToWorld(ship,local,false);
   Vec3 tipLocal=local.add(Vec3.atLowerCornerOf(facing().getNormal()));
   Vec3 tip=ship==null?tipLocal:VsPhysics.pointToWorld(ship,tipLocal,false);
   if(point==null||tip==null||!Double.isFinite(point.lengthSqr())){cancel();return;}
   if(!server.hasChunkAt(BlockPos.containing(point)))return;
   NavalMineEntity mine=FleetRegistry.CONTACT_MINE.get().create(server);
   if(mine==null){cancel();return;}mine.setPos(point.add(0,-mine.bodyOffset(),0));mine.setOwner(owner==null?null:server.getPlayerByUUID(owner));
   mine.markRailDrop();Vec3 direction=tip.subtract(point).normalize();mine.setYRot((float)Math.toDegrees(Math.atan2(-direction.x,-direction.z)));mine.yRotO=mine.getYRot();mine.setDeltaMovement(direction.scale(.05));
   mine.setXRot((float)Math.toDegrees(Math.atan2(direction.y,direction.horizontalDistance())));mine.xRotO=mine.getXRot();
   com.yourname.radaraddon.BreadMissileVsSafety.rememberLaunchContextAt(mine,worldPosition);
   com.yourname.radaraddon.BreadMissileVsSafety.applyLaunchInertiaNowBallistic(mine);
   if(!server.noCollision(mine)||!server.addFreshEntity(mine)){cancel();return;}
   loaded=false;owner=null;changed(); // Only successful authoritative spawn consumes the round.
  }
  phase++;
  if(phase>=MineRailRules.END){
   for(int i=0;i<nodes.size()-1;i++){nodes.get(i).loaded=nodes.get(i+1).loaded;nodes.get(i).owner=nodes.get(i+1).owner;}
   var last=nodes.get(nodes.size()-1);last.loaded=false;last.owner=null;
   for(var b:nodes)b.changed();cancel();
  }else changed();
 }
 public static void tick(Level level,BlockPos p,BlockState s,MineRailBlockEntity b){
  if(!(level instanceof ServerLevel server)||!VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
  if(b.seek!=null)b.lookup();
  if(b.phase==-2)b.scan();else if(b.phase>=0)b.animate(server);
 }
 public float visualPhase(float partial){
  MineRailBlockEntity root=lease==null?this:at(lease);
  return root==null||root.phase<0?-1:Math.min(MineRailRules.END,root.phase+Math.max(0,Math.min(2,level.getGameTime()-root.visualStamp))+partial);
 }
 @Override protected void saveAdditional(CompoundTag n){super.saveAdditional(n);n.putBoolean("Loaded",loaded);n.putBoolean("Powered",powered);n.putInt("Phase",phase);if(owner!=null)n.putUUID("Owner",owner);if(lease!=null)n.putLong("Lease",lease.asLong());if(seek!=null)n.putLong("Seek",seek.asLong());n.putLongArray("Chain",chain.stream().mapToLong(BlockPos::asLong).toArray());}
 @Override public void load(CompoundTag n){super.load(n);visualStamp=n.getLong("PhaseTime");loaded=n.getBoolean("Loaded");phase=n.contains("Phase")?Math.max(-2,Math.min(MineRailRules.END-1,n.getInt("Phase"))):-1;lease=n.contains("Lease")?BlockPos.of(n.getLong("Lease")):null;if(n.getBoolean("VisualOnly"))return;powered=n.getBoolean("Powered");owner=n.hasUUID("Owner")?n.getUUID("Owner"):null;seek=n.contains("Seek")?BlockPos.of(n.getLong("Seek")):null;chain.clear();for(long p:n.getLongArray("Chain"))chain.add(BlockPos.of(p));if(phase!=-1&&(chain.isEmpty()||!chain.get(0).equals(worldPosition)))phase=-1;}
 @Override public CompoundTag getUpdateTag(){CompoundTag n=new CompoundTag();n.putBoolean("VisualOnly",true);n.putLong("PhaseTime",level==null?0:level.getGameTime());n.putBoolean("Loaded",loaded);n.putInt("Phase",phase);if(lease!=null)n.putLong("Lease",lease.asLong());return n;}
 @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
 @Override public AABB getRenderBoundingBox(){return new AABB(worldPosition).inflate(2);}
}
