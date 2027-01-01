package com.yourname.radaraddon.fleet;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.bread.procedures.*;
import com.yourname.radaraddon.bread.cannon.*;
import com.yourname.radaraddon.airborne.PendingPgBind;
import com.yourname.radaraddon.eo.OpticalWeaponService;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.*;
public class FleetLauncherBlockEntity extends BlockEntity implements com.yourname.radaraddon.thermal.ThermalEmitter {
 private int mask,selected,pendingCell=-1,remaining;
 private CompoundTag pending=new CompoundTag();
 private FleetLaunchTicket crewReceipt;
 private CompoundTag advancedSequence;
 private long advancedAt=Long.MIN_VALUE;
 private void finishCrew(boolean fired){if(crewReceipt!=null){crewReceipt.finish(fired);crewReceipt=null;}}
 private final long[] launched=new long[16];
 private final long[] manualTimes=new long[16];
 private final float[] manualFrom=new float[16];
 private int manualMask;
 public boolean powered;
 // Main-thread, transient campaign assembly guard. Never persisted or shared across launchers.
 boolean fillingCampaignStructure;
 public boolean structured;
 /** Set when the chunk loads: the next structure check refills lost collision cells (not saved). */
 public boolean repairOnCheck;
 private int capGone;
 private final java.util.UUID[] capIds=new java.util.UUID[16];
 public int capGone(){return capGone;}
 public FleetLauncherBlockEntity(BlockPos p,BlockState s){super(FleetRegistry.LAUNCHER_BE.get(),p,s);java.util.Arrays.fill(launched,Long.MIN_VALUE);}
 /** Thermal (10-21): launchers are drawn by their BER, so the thermal pass needs them registered. SAM batteries run generators; a fresh launch glows. */
 @Override public int thermalHeat(){
  if(level==null)return 0;long now=level.getGameTime();
  for(int i=0;i<kind().cells&&i<launched.length;i++)if(launched[i]!=Long.MIN_VALUE&&now-launched[i]>=0&&now-launched[i]<200)return 236;
  return kind().sam()?178:150;
 }
 @Override public void setRemoved(){finishCrew(false);com.yourname.radaraddon.thermal.ThermalEmitters.removed(this);super.setRemoved();}
 @Override public void onChunkUnloaded(){finishCrew(false);com.yourname.radaraddon.thermal.ThermalEmitters.removed(this);super.onChunkUnloaded();}
 @Override public void onLoad(){super.onLoad();com.yourname.radaraddon.thermal.ThermalEmitters.loaded(this);if(structured&&level instanceof ServerLevel&&com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)&&level.getBlockEntity(worldPosition)==this){repairOnCheck=true;level.scheduleTick(worldPosition,getBlockState().getBlock(),20);}}
 /**
  * The block here is a launcher. False for a launcher entity left under another block (a contraption swap that carried its NBT onto a
  * bread rack: player crash 10-25, the EO pod's rack check cast it every tick); such an entity does nothing, and kind() answers the last
  * launcher kind seen instead of throwing.
  */
 public boolean intact(){return getBlockState().getBlock() instanceof FleetLauncherBlock;}
 private FleetLauncherKind lastKind=FleetLauncherKind.values()[0];
 public FleetLauncherKind kind(){if(getBlockState().getBlock() instanceof FleetLauncherBlock b)lastKind=b.kind;return lastKind;}
 public int selected(){return selected;}
 public boolean busy(){return pendingCell>=0;}
 /** Read the original selected-cell cadence as well as the lid; an idle lid alone is not ready. */
 public boolean launchReady(){
  if(!intact()||busy()||!com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(level))return false;
  reconcile();int cell=FleetMagazine.next(mask,selected,kind().cells);
  return cell>=0&&(launched[cell]==Long.MIN_VALUE||level.getGameTime()-launched[cell]>=kind().openTicks*2+55);
 }
 /** FCR weapon row cell picture (FCR-W1): loaded cells, the cell in its launch sequence and its progress. */
 public FleetCellState cellState(int inFlight){reconcile();return new FleetCellState(kind().cells,mask,pendingCell,busy()?FleetCellState.launchPct(kind().openTicks,remaining):-1,inFlight);}
 public int ammo(){reconcile();return Integer.bitCount(mask);}
 public int mask(){reconcile();return mask;}
 private void reconcile(){
  if(!intact())return;
  int count=Math.min(kind().cells,getBlockState().getValue(FleetLauncherBlock.AMMO));
  mask=FleetMagazine.sanitize(mask,kind().cells);
  while(Integer.bitCount(mask)<count){int old=mask;mask=FleetMagazine.load(mask,selected,kind().cells);resetLoadedCell(old);}
  while(Integer.bitCount(mask)>count)mask&=mask-1;
 }
 public void selectNext(){selected=(selected+1)%kind().cells;changed(null,worldPosition);}
 public boolean reload(){
  if(busy()||ammo()>=kind().cells)return false;
  int oldMask=mask;mask=FleetMagazine.load(mask,selected,kind().cells);resetLoadedCell(oldMask);setCount(null,worldPosition);return true;
 }
 public void toggleHatch(){
  if(level==null||kind().openTicks==0)return;
  if(kind().sam())return;
  if(kind().ejectsCap()){if((capGone&(1<<selected))!=0)restoreCap(selected,null);else ejectCap(selected,null,worldPosition,worldPosition);return;}
  manualFrom[selected]=manualHatch(selected,0);manualTimes[selected]=level.getGameTime();manualMask^=1<<selected;changed(null,worldPosition);
 }
 private float manualHatch(int i,float partial){
  if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level)||kind().openTicks==0)return 0;
  float t=Math.max(0,Math.min(1,(level.getGameTime()-manualTimes[i]+partial)/kind().openTicks));
  return manualFrom[i]+(((manualMask&(1<<i))!=0?1:0)-manualFrom[i])*t;
 }
 public float launchAge(int i,float partial){
  if(level==null||launched[i]==Long.MIN_VALUE)return -1;
  float age=level.getGameTime()-launched[i]+partial;
  return pendingCell==i?Math.min(kind().openTicks,Math.max(0,age)):Math.min(120,Math.max(0,age));
 }
 private void resetLoadedCell(int oldMask){
  if(!kind().sam())return;
  int added=mask&~oldMask;
  for(int i=0;i<kind().cells;i++)if((added&(1<<i))!=0){launched[i]=Long.MIN_VALUE;capGone&=~(1<<i);}
 }
 public float hatch(int i,float partial){
  if(!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return 0;
  if(launched[i]==Long.MIN_VALUE)return manualHatch(i,partial);
  long age=level.getGameTime()-launched[i];if(age<0||age>200)return manualHatch(i,partial);
  return Math.max(manualHatch(i,partial),FleetMagazine.hatch(age+partial,kind().openTicks));
 }
 public boolean request(AbstractContraptionEntity ace,BlockPos local,BlockPos original){
  if(level instanceof ServerLevel sl&&com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(sl,original))return false;
  return requestNative(ace,local,original,null);
 }
 /** Crew holds this exact mount; ordinary redstone/ECS/pod calls cannot race its launch request. */
 public FleetLaunchTicket requestCrew(AbstractContraptionEntity ace,BlockPos local,BlockPos original,net.minecraft.server.level.ServerPlayer operator){
  if(!(level instanceof ServerLevel sl)||operator==null||busy()
    ||!com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(sl,original)
    ||com.yourname.radaraddon.crew.CrewGun.mountOperator(sl,original)!=operator)return FleetLaunchTicket.rejected();
  finishCrew(false);var receipt=new FleetLaunchTicket();crewReceipt=receipt;
  boolean accepted=false;
  try{accepted=requestNative(ace,local,original,operator);return receipt;}
  finally{if(!accepted&&crewReceipt==receipt)finishCrew(false);}
 }
 private boolean requestNative(AbstractContraptionEntity ace,BlockPos local,BlockPos original,net.minecraft.server.level.ServerPlayer operator){
  if(!(level instanceof ServerLevel sl)||!launchReady())return false;
  if(getPersistentData().hasUUID("DailyUnit") || getPersistentData().contains("eventFixture") || com.yourname.radaraddon.eventplatform.air.EventAir.node(sl,worldPosition)!=null)return false;
  if(com.yourname.radaraddon.campaign.CampaignBases.at(sl,original)!=null)return false;
  reconcile();int cell=FleetMagazine.next(mask,selected,kind().cells);if(cell<0)return false;
  if(launched[cell]!=Long.MIN_VALUE&&level.getGameTime()-launched[cell]<kind().openTicks*2+55)return false;
  if(kind().round==FleetRound.KH38MT && !OpticalWeaponService.canLaunchInfrared(sl,original))return false;
  Projectile arrow=FleetLaunch.create(sl,kind().round);if(arrow==null)return false;
  if(kind().round.antiMissile()){
   // ART-INT-1: an interceptor needs an incoming missile: the ECS track (AmPendingThreat) or the nearest valid one in reach.
   Vec3 at=worldPoint(Vec3.atCenterOf(local),ace,original);
   Entity threat=at==null?null:com.yourname.radaraddon.antimissile.AmLaunch.lockFor(sl,original,at,arrow);
   if(threat==null)return false;
   com.yourname.radaraddon.aps.ApsInterceptorGuidance.tagLock(arrow,threat);
  }else{
  // Zero-delay EO racks bind the restored projectile in FleetLaunch, preserving the first observation.
  boolean bindOnRelease=kind().round==FleetRound.KH38MT||kind().round==FleetRound.VIKHR;
  if(!bindOnRelease&&!kind().round.unguided()&&kind().round!=FleetRound.MK62&&!kind().round.airDefense()&&!kind().round.antiRadiation())OpticalWeaponService.bindBeforeSpawn(arrow,original);
  if(!kind().round.unguided()&&kind().round!=FleetRound.KH38MT&&!OpticalWeaponService.owns(arrow)){
   long ship=PendingPgBind.peekShipId();if(ship!=0)arrow.getPersistentData().putLong("target_ship",ship);
   Vec3 aim=PendingPgBind.peekAim();
   if(aim==null&&getPersistentData().getBoolean("\u5750\u6807\u6A21\u5F0F"))aim=new Vec3(getPersistentData().getDouble("target_x"),getPersistentData().getDouble("target_y"),getPersistentData().getDouble("target_z"));
   if(aim!=null&&!Double.isFinite(aim.lengthSqr()))return false;
   if(aim!=null){var n=arrow.getPersistentData();n.putBoolean("\u5750\u6807\u6A21\u5F0F",true);n.putDouble("target_x",aim.x);n.putDouble("target_y",aim.y);n.putDouble("target_z",aim.z);}
  }
  if(kind().round.antiRadiation())FleetArmGuidance.prepare(arrow);
  }
  if(getPersistentData().hasUUID("NavalLoader"))arrow.setOwner(sl.getPlayerByUUID(getPersistentData().getUUID("NavalLoader")));
  if(operator!=null)arrow.setOwner(operator);
  if(!com.yourname.radaraddon.bread.cannon.CrewRackGps.prepare(sl,original,arrow))return false;
  if(!com.yourname.radaraddon.crew.CrewRadarLaunch.stamp(sl,arrow,operator,original,kind().round))return false;
  if(!com.yourname.radaraddon.crew.CrewArmLaunch.prepare(sl,original,arrow))return false;
  if(kind().exactHandoff())SamRadarScope.bind(arrow);
  pending=new CompoundTag();arrow.save(pending);pendingCell=cell;remaining=kind().openTicks;
  launched[cell]=level.getGameTime();changed(ace,local);
  if(remaining==0){int before=mask;advance(ace,local,original);return mask!=before;}
  return true;
 }
 public boolean requestCampaign(Projectile arrow){
  if(getPersistentData().hasUUID("DailyUnit")&&!com.yourname.radaraddon.campaign.DailyDefense.authorized(this,arrow.getPersistentData()))return false;
  if(getPersistentData().contains("eventFixture")&&!getPersistentData().getString("eventFixture").equals(arrow.getPersistentData().getString("eventStation")))return false;
  if(level instanceof ServerLevel sl&&com.yourname.radaraddon.crew.CrewGun.crewOwnsMount(sl,worldPosition))return false;
  if(!(level instanceof ServerLevel)||busy()||ammo()<=0||!kind().sam())return false;
  int cell=FleetMagazine.next(mask,selected,kind().cells);
  if(cell<0)return false;pending=new CompoundTag();arrow.save(pending);pendingCell=cell;remaining=kind().openTicks;launched[cell]=level.getGameTime();changed(null,worldPosition);return true;
 }
 public void campaignAmmo(int amount){if(level==null||busy())return;int desired=Math.max(0,Math.min(kind().cells,amount));if(ammo()==desired)return;mask=desired==0?0:(1<<desired)-1;setCount(null,worldPosition);}
 public boolean eventPrepare(String id){
  var data=getPersistentData();
  if(id.equals(data.getString("eventRack")))return true;
  eventRestore();
  if(busy())return false;
  data.putInt("eventMask",mask());
  data.putInt("eventSelected",selected);
  data.putString("eventRack",id);
  campaignAmmo(kind().cells);
  setChanged();
  return true;
 }
 public void eventRestore(){
  var data=getPersistentData();
  if(!data.contains("eventRack"))return;
  if(busy()&&pending.getCompound("ForgeData").contains("eventStation"))cancel(null,worldPosition);
  mask=FleetMagazine.sanitize(data.getInt("eventMask"),kind().cells);
  selected=Math.floorMod(data.getInt("eventSelected"),kind().cells);
  java.util.Arrays.fill(launched,Long.MIN_VALUE);
  data.remove("eventMask");
  data.remove("eventSelected");
  data.remove("eventRack");
  setCount(null,worldPosition);
 }
 public static void tickWorld(Level l,BlockPos p,BlockState s,FleetLauncherBlockEntity be){
  if(l instanceof ServerLevel sl&&be.intact()&&be.getPersistentData().contains("eventRack")
      &&com.yourname.radaraddon.vs2.VsPhysics.isLiveLevel(sl)
      &&com.yourname.radaraddon.eventplatform.air.EventAir.node(sl,p)==null)be.eventRestore();
  be.advance(null,p,p);
 }
 public void advance(AbstractContraptionEntity ace,BlockPos local,BlockPos original){
  if(!(level instanceof ServerLevel sl)||!intact()||!busy()||!com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(level))return;
  // CBC's native tick and Create's movement actor can both visit the same BE in one tick.
  if(advancedSequence==pending&&advancedAt==level.getGameTime())return;
  advancedSequence=pending;advancedAt=level.getGameTime();
  if(pending.getCompound("ForgeData").hasUUID("DailyBank")&&!com.yourname.radaraddon.campaign.DailyDefense.authorized(this,pending.getCompound("ForgeData"))){cancel(ace,local);return;}
  if(!com.yourname.radaraddon.crew.CrewRadarLaunch.valid(sl,pending)){cancel(ace,local);return;}
  if(pending.getCompound("ForgeData").getLong("CampaignSource")!=0 && !com.yourname.radaraddon.campaign.CampaignBases.authorized(sl,pending)){cancel(ace,local);return;}
  if(kind().ejectsCap()&&(capGone&(1<<pendingCell))==0&&!ejectCap(pendingCell,ace,local,original))return;
  if(remaining>0){
   if(kind().sam()){
    int age=kind().openTicks-remaining;var spec=SamCatalog.get(kind());
    // Hot-launch exhaust vents at the rear until the moving nozzle clears its tube.
    Vec3 artNozzle=spec.nozzle(pendingCell,age>=25?age:0);
    if(kind().coldSam())artNozzle=spec.nozzle(pendingCell,0).add(spec.direction(pendingCell).scale(kind().round.halfLength()*2+.45));
    Direction facing=getBlockState().getValue(FleetLauncherBlock.FACING);
    Vec3 localNozzle=Vec3.atLowerCornerOf(local).add(.5,0,.5).add(FleetLaunchGeometry.rotate(artNozzle,facing));
    Vec3 world=worldPoint(localNozzle,ace,original);
    Vec3 tipFx=worldPoint(localNozzle.add(FleetLaunchGeometry.rotate(spec.direction(pendingCell),facing)),ace,original);
    if(world!=null&&tipFx!=null&&Double.isFinite(world.lengthSqr()))SamLaunchFx.tick(sl,kind(),age,world,tipFx.subtract(world).normalize());
   }
   // A paused/unloaded launcher resumes with its lid at the matching stage, never fires through a closed lid.
   launched[pendingCell]=level.getGameTime()-(kind().openTicks-remaining);
   remaining--;changed(ace,local);return;
  }
  Entity loaded=EntityType.loadEntityRecursive(pending,sl,e->e);
  if(!(loaded instanceof Projectile arrow)){cancel(ace,local);return;}
  reconcile();if((mask&(1<<pendingCell))==0){cancel(ace,local);return;}
  Vec3 off=FleetLaunchGeometry.rotate(FleetLaunchGeometry.offset(kind(),pendingCell),getBlockState().getValue(FleetLauncherBlock.FACING));
  Vec3 direction=kind().vertical()?new Vec3(0,1,0):Vec3.atLowerCornerOf(getBlockState().getValue(FleetLauncherBlock.FACING).getNormal());
  if(kind()==FleetLauncherKind.TERMIT_RACK||kind()==FleetLauncherKind.TERMIT_BOX)
   direction=direction.scale(Math.cos(Math.toRadians(11.5))).add(0,Math.sin(Math.toRadians(11.5)),0).normalize();
  if(kind().sam()){
   var spec=SamCatalog.get(kind());direction=FleetLaunchGeometry.rotate(spec.direction(pendingCell),getBlockState().getValue(FleetLauncherBlock.FACING));
   arrow.getPersistentData().putFloat("SamReleaseSpeed",spec.speed(pendingCell));
  }
  double half=kind().round.halfLength()*(kind().round==FleetRound.MK62?1.25:1);
  Vec3 base=Vec3.atCenterOf(local).add(off).subtract(direction.scale(half));
  Vec3 from,tip;
  if(ace!=null){
   from=com.yourname.radaraddon.cannon.CannonScopeAttachments.ensureWorldCoords(sl,original,ace.toGlobalVector(base,0));
   tip=com.yourname.radaraddon.cannon.CannonScopeAttachments.ensureWorldCoords(sl,original,ace.toGlobalVector(base.add(direction),0));
  }else{
   Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl,original);
   from=ship==null?base:com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,base,false);
   tip=ship==null?base.add(direction):com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,base.add(direction),false);
  }
  if(from==null||tip==null||!Double.isFinite(from.lengthSqr())){cancel(ace,local);return;}
  Vec3 dir=tip.subtract(from).normalize();
  Vec3 heading=worldPoint(base.add(Vec3.atLowerCornerOf(getBlockState().getValue(FleetLauncherBlock.FACING).getNormal())),ace,original);
  if(heading!=null)FleetFlight.course(arrow,heading.subtract(from));
  arrow.getPersistentData().putBoolean("FleetVerticalLaunch",kind().vertical());
  boolean event=arrow.getPersistentData().contains("eventStation");
  boolean daily=arrow.getPersistentData().hasUUID("DailyBank");
  boolean released=event ? com.yourname.radaraddon.eventplatform.air.EventAir.release(sl,original,arrow,from,dir)
      : daily ? com.yourname.radaraddon.campaign.DailyDefense.release(sl,this,arrow,from,dir)
      : FleetLaunch.spawn(sl,arrow,original,from,dir);
  if(!released){cancel(ace,local);return;}
  mask=FleetMagazine.commit(mask,pendingCell,true);selected=(pendingCell+1)%kind().cells;pendingCell=-1;pending=new CompoundTag();
  finishCrew(true);
  setCount(ace,local);
  if(event||daily)return;
  OpticalWeaponService.committedSpawn(sl,original,arrow);
  com.yourname.radaraddon.crew.CrewOpticalStations.launched(sl,original,arrow);
  if(kind().exactHandoff())SamRadarLink.spawned(sl,arrow,original);
  // APU-6 is a reloadable tube assembly, including at 0/6.
  if(mask==0&&kind().cells==1&&kind().standardRack()&&kind()!=FleetLauncherKind.O25){
   BlockState empty=MountableWeaponRack.copyFacing(getBlockState(),com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.RACK.get().defaultBlockState());
   if(ace!=null){ace.setBlock(local,new StructureBlockInfo(local,empty,null));com.yourname.radaraddon.contraption.ContraptionBlockEntitySwap.sync(ace.getContraption(),ace.level(),local,empty,null);}
   else level.setBlock(worldPosition,empty,3);
  }
 }
 public void interactMounted(net.minecraft.world.entity.player.Player player,net.minecraft.world.InteractionHand hand,AbstractContraptionEntity ace,BlockPos local,BlockPos original){
  getPersistentData().putUUID("NavalLoader",player.getUUID());
  var stack=player.getItemInHand(hand);
  if(stack.getItem()==FleetRegistry.AMMO.get(kind().round).get()){
   if(!busy()&&ammo()<kind().cells){int oldMask=mask;mask=FleetMagazine.load(mask,selected,kind().cells);resetLoadedCell(oldMask);setCount(ace,local);if(!player.getAbilities().instabuild)stack.shrink(1);}return;
  }
  if(!stack.isEmpty())return;
  if(player.isShiftKeyDown())selected=(selected+1)%kind().cells;
  else if(kind().ejectsCap()){
   if((capGone&(1<<selected))!=0)restoreCap(selected,null,ace,local);else ejectCap(selected,ace,local,original);
  }else if(kind().openTicks>0&&!kind().sam()){manualFrom[selected]=manualHatch(selected,0);manualTimes[selected]=level.getGameTime();manualMask^=1<<selected;}
  changed(ace,local);
  player.displayClientMessage(net.minecraft.network.chat.Component.translatable("fleet.radaraddon.launcher_status",selected+1,ammo(),kind().cells,busy()?"…":""),true);
 }
 private Vec3 worldPoint(Vec3 localPoint,AbstractContraptionEntity ace,BlockPos original){
  ServerLevel sl=(ServerLevel)level;
  if(ace!=null)return com.yourname.radaraddon.cannon.CannonScopeAttachments.ensureWorldCoords(sl,original,ace.toGlobalVector(localPoint,0));
  Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(sl,original);
  return ship==null?localPoint:com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,localPoint,false);
 }
 private boolean ejectCap(int cell,AbstractContraptionEntity ace,BlockPos local,BlockPos original){
  if(!(level instanceof ServerLevel sl)||!kind().ejectsCap())return false;
  Vec3 off=FleetLaunchGeometry.rotate(FleetLaunchGeometry.offset(kind(),cell),getBlockState().getValue(FleetLauncherBlock.FACING));
  Vec3 pos=Vec3.atCenterOf(local).add(off),world=worldPoint(pos,ace,original),tip=worldPoint(pos.add(0,1,0),ace,original);
  if(world==null||tip==null||!Double.isFinite(world.lengthSqr())||!Double.isFinite(tip.lengthSqr()))return false;
  FleetCapEntity cap=FleetRegistry.CAP.get().create(sl);if(cap==null)return false;
  Vec3 side=FleetLaunchGeometry.rotate(new Vec3(kind().cells==2&&cell==0?-1:1,0,0),getBlockState().getValue(FleetLauncherBlock.FACING));
  Vec3 sideWorld=worldPoint(pos.add(side),ace,original);if(sideWorld==null||!Double.isFinite(sideWorld.lengthSqr()))return false;
  cap.setup(kind(),cell,original,world,tip.subtract(world).normalize(),sideWorld.subtract(world).normalize());
  if(!sl.addFreshEntity(cap))return false;
  sl.playSound(null,world.x,world.y,world.z,net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_OPEN,net.minecraft.sounds.SoundSource.BLOCKS,1.4f,.65f);
  sl.playSound(null,world.x,world.y,world.z,net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,net.minecraft.sounds.SoundSource.BLOCKS,.35f,1.8f);
  capGone|=1<<cell;capIds[cell]=cap.getUUID();changed(ace,local);return true;
 }
 public boolean restoreCap(int cell,java.util.UUID expected){return restoreCap(cell,expected,null,worldPosition);}
 private boolean restoreCap(int cell,java.util.UUID expected,AbstractContraptionEntity ace,BlockPos local){
  if(!(level instanceof ServerLevel sl)||busy()||cell<0||cell>=kind().cells||(capGone&(1<<cell))==0)return false;
  if(expected!=null&&!expected.equals(capIds[cell]))return false;
  if(capIds[cell]!=null&&sl.getEntity(capIds[cell]) instanceof FleetCapEntity cap)cap.discard();
  capGone&=~(1<<cell);capIds[cell]=null;launched[cell]=Long.MIN_VALUE;changed(ace,local);return true;
 }
 private void cancel(AbstractContraptionEntity ace,BlockPos local){finishCrew(false);if(kind().sam()&&pendingCell>=0)launched[pendingCell]=Long.MIN_VALUE;pendingCell=-1;pending=new CompoundTag();changed(ace,local);}
 private void setCount(AbstractContraptionEntity ace,BlockPos local){
  BlockState next=getBlockState().setValue(FleetLauncherBlock.AMMO,Integer.bitCount(mask));
  setBlockState(next);
  if(ace==null&&level!=null)level.setBlock(worldPosition,next,3);
  changed(ace,local);
  if(level instanceof ServerLevel&&kind()==FleetLauncherKind.VIKHR_APU6)
   com.yourname.radaraddon.LaserPodRackScan.invalidateCacheNear(worldPosition);
 }
 private void changed(AbstractContraptionEntity ace,BlockPos local){
  setChanged();if(level==null||level.isClientSide)return;
  if(ace!=null)ace.setBlock(local,new StructureBlockInfo(local,getBlockState(),saveWithFullMetadata()));
  else level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),3);
 }
 @Override protected void saveAdditional(CompoundTag n){super.saveAdditional(n);n.putInt("FleetSchema",3);n.putBoolean("FleetStructured",structured);n.putInt("FleetCapGone",capGone);for(int i=0;i<16;i++)if(capIds[i]!=null)n.putUUID("FleetCap"+i,capIds[i]);n.putInt("FleetMask",mask);n.putInt("FleetSelected",selected);n.putInt("FleetPendingCell",pendingCell);n.putInt("FleetRemaining",remaining);n.put("FleetPending",pending.copy());n.putLongArray("FleetLaunchTimes",launched);n.putBoolean("FleetPowered",powered);n.putInt("FleetManualMask",manualMask);n.putLongArray("FleetManualTimes",manualTimes);for(int i=0;i<16;i++)n.putFloat("FleetManualFrom"+i,manualFrom[i]);}
 @Override public void load(CompoundTag n){super.load(n);structured=n.getBoolean("FleetStructured");capGone=FleetMagazine.sanitize(n.getInt("FleetCapGone"),kind().cells);for(int i=0;i<16;i++)capIds[i]=n.hasUUID("FleetCap"+i)?n.getUUID("FleetCap"+i):null;mask=FleetMagazine.sanitize(n.getInt("FleetMask"),kind().cells);selected=Math.floorMod(n.getInt("FleetSelected"),kind().cells);pendingCell=n.contains("FleetPendingCell")?n.getInt("FleetPendingCell"):-1;remaining=Math.max(0,Math.min(kind().openTicks,n.getInt("FleetRemaining")));pending=n.getCompound("FleetPending").copy();if(pendingCell<0||pendingCell>=kind().cells||pending.isEmpty())pendingCell=-1;long[] a=n.getLongArray("FleetLaunchTimes");java.util.Arrays.fill(launched,Long.MIN_VALUE);System.arraycopy(a,0,launched,0,Math.min(16,a.length));powered=n.getBoolean("FleetPowered");manualMask=FleetMagazine.sanitize(n.getInt("FleetManualMask"),kind().cells);long[] mt=n.getLongArray("FleetManualTimes");System.arraycopy(mt,0,manualTimes,0,Math.min(16,mt.length));for(int i=0;i<16;i++){float f=n.getFloat("FleetManualFrom"+i);manualFrom[i]=Float.isFinite(f)?Math.max(0,Math.min(1,f)):0;}}
 @Override public CompoundTag getUpdateTag(){return saveWithoutMetadata();}
 @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
 @Override public AABB getRenderBoundingBox(){return new AABB(worldPosition).inflate(kind().sam()?24:11);}
}
