package flightbench;
import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import com.yourname.radaraddon.vs2.*;
import com.yourname.radaraddon.world.ChunkFreeWeapons;
import com.yourname.radaraddon.munition.terrain.*;

/** Actual Forge/VS contact probe, isolated disposable world only. No Minecraft/VS stubs. */
@Mod.EventBusSubscriber(modid="hsebenchprobe")
public final class FlightRadarProbe {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 public static long targetShip; public static BlockPos targetCell;
 public static java.util.List<BlockPos> targetBlocks=java.util.List.of();
 static int tick,stage,stageAt,fired,removedAt; static Object ship,voxelReadback;static Entity round;
 static Vec3 target;static final List<BlockPos> blocks=new ArrayList<>();
 public static volatile boolean done,failed;static boolean exiting;
 static void log(String s){try{Files.writeString(OUT.resolve("flight-radar-cases.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){throw new RuntimeException(e);}}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
  if("false".equalsIgnoreCase(System.getenv("F15_CONTACT"))){done=true;return;}
  if(done||e.phase!=TickEvent.Phase.END)return;
  var level=e.getServer().m_129783_();if(level.m_6907_().isEmpty())return;
  try{
   tick++;
   if(tick==20){
    var p=level.m_6907_().get(0);p.m_143403_(net.minecraft.world.level.GameType.CREATIVE);p.m_6021_(0,650,0);
    level.m_8615_(6000);
    log("START native collision fingerprint="+AmmoVanillaHeightCapture.fingerprint(level));
   }
   if(tick<40)return;
   if(stageAt==0){stageAt=tick;setup(level);return;}
   if(tick-stageAt<30)return;
   if(round==null){fire(level);fired=tick;return;}
   int age=tick-fired;
   if(stage==1 && age==60 && voxelReadback!=null)log("PHYSICS_READBACK final="+voxelReadback.getClass().getMethod("result").invoke(voxelReadback));
   if(age<20||age%20==0) log("ROUND stage="+stage+" dt="+age+" pos="+round.m_20182_()+" delta="+round.m_20184_()+" removed="+round.m_213877_()+" terminal="+round.getPersistentData().m_128471_("radaraddon_destruction_terminal"));
   if(stage==2 && age%5==0){var at=round.m_20182_();var sample=AmmoBaseHeightService.lookupChunkFree(level,(int)Math.floor(at.f_82479_)>>4,(int)Math.floor(at.f_82481_)>>4);log("HEIGHT dt="+age+" sample="+sample+" cached="+AmmoBaseHeightService.cached(level)+" pending="+AmmoBaseHeightService.pending(level)+" unsupported="+AmmoBaseHeightService.unsupported(level));}
   if(stage==1 && age<=12){
    if(age==1){
     BlockPos probe=blocks.get(blocks.size()/2);
     targetShip=VsPhysics.shipId(ship);targetCell=probe;targetBlocks=java.util.List.copyOf(blocks);
     try{voxelReadback=VsPhysics.class.getMethod("probeShipVoxel",Object.class,int.class,int.class,int.class).invoke(null,ship,probe.m_123341_(),probe.m_123342_(),probe.m_123343_());}
     catch(NoSuchMethodException baseline){log("PHYSICS_READBACK unavailable-in-baseline");}
    }
    if(voxelReadback!=null)log("PHYSICS_READBACK dt="+age+" result="+voxelReadback.getClass().getMethod("result").invoke(voxelReadback));
    Object loaded=VsPhysics.loadedShipById(level,VsPhysics.shipId(ship));
    var ray=WorldShipRayClip.clipShip(level,VsPhysics.shipId(ship),round.m_20182_().m_82546_(round.m_20184_()),round.m_20182_().m_82549_(round.m_20184_()));
    var box=VsPhysics.localBounds(ship);Vec3 local=VsPhysics.pointToLocal(ship,round.m_20182_(),false);
    if(age==5 || age==6){
     Vec3 a=VsPhysics.pointToLocal(ship,round.m_20182_().m_82546_(round.m_20184_()),false),b=VsPhysics.pointToLocal(ship,round.m_20182_().m_82549_(round.m_20184_()),false);
     BlockPos cell=blocks.get(blocks.size()/2);var yard=VsPhysics.shipLevel(level,ship);
     var source=((ServerLevel)yard).m_7726_();var now=source.m_7131_(cell.m_123341_()>>4,cell.m_123343_()>>4);
     var visible=net.minecraft.server.level.ChunkMap.class.getDeclaredMethod("m_140327_",long.class);visible.setAccessible(true);
     var holder=(net.minecraft.server.level.ChunkHolder)visible.invoke(source.f_8325_,net.minecraft.world.level.ChunkPos.m_45589_(cell.m_123341_()>>4,cell.m_123343_()>>4));
     var last=holder==null?null:holder.m_140089_();var state=last==null?null:last.m_8055_(cell);
     log("RAY_READONLY cell="+cell+" now="+now+" holder="+holder+" last="+last+" state="+state+" full="+(holder==null?null:holder.m_140082_().getNow(null))+" from="+a+" to="+b);

    }
    log("HULL dt="+age+" loaded="+(loaded!=null)+" bounds="+VsPhysics.worldBounds(ship)+" localBounds="+box+" missileLocal="+local+" armed="+com.yourname.radaraddon.BreadMissileVsSafety.isArmed(round)+" ray="+ray);
   }
   if(round.m_213877_() && removedAt==0)removedAt=tick;
   if((!round.m_213877_() && age<100) || (removedAt>0 && tick-removedAt<40))return;
   int destroyed=0,unavailable=0;
   for(BlockPos b:blocks){
    var chunk=level.m_7726_().m_7131_(b.m_123341_()>>4,b.m_123343_()>>4);
    if(chunk==null){unavailable++;continue;}
    if(chunk.m_8055_(b).m_60795_())destroyed++;
   }
   boolean terminal=round.getPersistentData().m_128471_("radaraddon_destruction_terminal");
   log("RESULT stage="+stage+" removed="+round.m_213877_()+" terminal="+terminal+" destroyed="+destroyed+"/"+blocks.size()+" unavailable="+unavailable+" at="+round.m_20182_()+" "+ChunkFreeWeapons.report(level));
   if(!round.m_213877_())round.m_146870_();
   if(!terminal)failed=true;
   if(++stage>=3){done=true;log("END contactCases="+stage+" failed="+failed);return;}
   round=null;stageAt=0;removedAt=0;blocks.clear();
  }catch(Throwable ex){log("ERROR "+ex);ex.printStackTrace();failed=true;done=true;}
 }
 static void setup(ServerLevel level){
  if(stage==2){
   ship=null;target=new Vec3(48000,40,48200);
   AmmoBaseHeightService.prepareChunkFreePass(level);
   AmmoBaseHeightService.prefetchChunkFree(level,new Vec3(48000,500,48200),new Vec3(0,-600,0));
   log("GROUND cached="+AmmoBaseHeightService.cached(level)+" pending="+AmmoBaseHeightService.pending(level));
   return;
  }
  var block=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft","white_wool"));
  BlockPos origin=new BlockPos(stage*32,240,8);
  int radius=stage==1?12:3;
  for(int x=-radius;x<=radius;x++)for(int y=-radius;y<=radius;y++){
   BlockPos p=origin.m_7918_(x,y,0);if(!level.m_46597_(p,block.m_49966_()))throw new IllegalStateException("wall placement");blocks.add(p);
  }
  if(stage==0){target=Vec3.m_82512_(origin);return;}
  ship=VS2ShipOps.createShipWithBlocks(level,origin,blocks);
  if(ship==null||!VsPhysics.setStatic(ship,true))throw new IllegalStateException("ship construction");
  if(!VsPhysics.teleportPose(level,ship,new Vec3(48000,240,48000),new org.joml.Quaterniond()))throw new IllegalStateException("ship teleport");
 }
 static void fire(ServerLevel level){
  if(stage==1){
   ship=VsPhysics.loadedShipById(level,VsPhysics.shipId(ship));var box=VsPhysics.localBounds(ship);
   target=VsPhysics.pointToWorld(ship,box.m_82399_(),false);
   blocks.clear();for(BlockPos b:BlockPos.m_121940_(BlockPos.m_274561_(box.f_82288_,box.f_82289_,box.f_82290_),BlockPos.m_274561_(box.f_82291_,box.f_82292_,box.f_82293_)))if(!level.m_46859_(b))blocks.add(b.m_7949_());
  }
  var type=ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("radaraddon","kh31p_missile"));round=type.m_20615_(level);
  Vec3 from=stage==2?new Vec3(target.f_82479_,500,target.f_82481_):target.m_82520_(0,0,-100);
  Vec3 velocity=stage==2?new Vec3(0,-30,0):new Vec3(0,0,30);
  round.m_6034_(from.f_82479_,from.f_82480_,from.f_82481_);round.m_20256_(velocity);round.m_20242_(true);round.f_19797_=80;
  com.yourname.radaraddon.fleet.FleetFlight.course(round,velocity);
  if(!level.m_7967_(round))throw new IllegalStateException("shot join rejected");
  int cx=(int)Math.floor(target.f_82479_)>>4,cz=(int)Math.floor(target.f_82481_)>>4;
  log("FIRE stage="+stage+" type=KH31 uuid="+round.m_20148_()+" from="+from+" target="+target+" full="+(level.m_7726_().m_7131_(cx,cz)!=null)+" free="+ChunkFreeWeapons.active(round)+" blocks="+blocks.size()+" heightCached="+AmmoBaseHeightService.cached(level)+" heightRejected="+AmmoBaseHeightService.rejected(level)+" heightUnsupported="+AmmoBaseHeightService.unsupported(level));
 }
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){
  if(e.phase!=TickEvent.Phase.END||!done||exiting)return;exiting=true;
  try{Files.writeString(OUT.resolve("contact-session.txt"),"result="+(failed?"INCOMPLETE":"END")+"\ncases="+stage+"\n");}catch(Exception ex){throw new RuntimeException(ex);}
  // The F15 phase follows in the same client; it owns normal exit.
 }
}
