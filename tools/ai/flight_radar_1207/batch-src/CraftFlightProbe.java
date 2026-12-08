package f15bench;
import com.yourname.radaraddon.testflight.craft.*;
import com.yourname.radaraddon.testflight.craft.client.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.nio.file.*;
import java.util.*;
import java.lang.reflect.*;
import java.io.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3d;
import org.joml.Quaterniond;
@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe")
public class CraftFlightProbe {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final boolean CONTACT=!"false".equalsIgnoreCase(System.getenv("F15_CONTACT"));
 static final boolean HIGH="true".equalsIgnoreCase(System.getenv("F15_HIGH_SPEED"));
 static final boolean NEUTRAL="true".equalsIgnoreCase(System.getenv("F15_NEUTRAL_DIAG"));
 static final int STOP=NEUTRAL?1400:HIGH?4400:2160, END=STOP+40;
 static volatile long serverStart,lastServerNs;
 static long lastFrame;static int frameCount;
 static final long[] frameNs=new long[60000],serverNs=new long[60000];
 static final int[] frameTick=new int[60000];static final double[] frameSpeed=new double[60000];
 static int above400,above500,wheelAttempts;static boolean directThrottle;
 static jdk.jfr.Recording recording;
 static volatile boolean diveRecovery;
 static volatile int age,flight;static volatile boolean done;static volatile Object ship;static BlockPos seat;
 static volatile int photo;static String lastError="";static boolean error;static boolean mounted,started;static volatile double speed;
 static void log(String s){try{Files.writeString(OUT.resolve("craft-flight.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){throw new RuntimeException(e);}}
 static Object call(Object o,String name)throws Exception{return o.getClass().getMethod(name).invoke(o);}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
  if(done || !flightbench.FlightRadarProbe.done)return;
  if(e.phase==TickEvent.Phase.START){serverStart=System.nanoTime();return;}
  lastServerNs=System.nanoTime()-serverStart;
  var server=e.getServer();var level=server.m_129783_();if(level.m_6907_().isEmpty())return;ServerPlayer p=level.m_6907_().get(0);
  try{
   age++;
   if(age==20){
    log("START native VMod user blueprint highSpeed="+HIGH+" contact="+CONTACT);level.m_8615_(6000);p.m_143403_(net.minecraft.world.level.GameType.CREATIVE);p.m_6021_(0,650,0);
    server.m_6846_().m_5749_(p.m_36316_());
    byte[] raw=Files.readAllBytes(Path.of("D:/CodexBuilds/f15-control-1206/F15C AC0.vschem"));
    CompoundTag tag=NbtIo.m_128939_(new ByteArrayInputStream(raw,55,raw.length-55));
    Class<?> cls=Class.forName("net.spaceeye.vmod.schematic.VModShipSchematicV2");Object schem=cls.getConstructor().newInstance();
    for(String method:List.of("deserializeShipData","deserializeExtraData","deserializeBlockPalette","deserializeGridDataInfo","deserializeExtraBlockData","deserializeEntityData"))cls.getMethod(method,CompoundTag.class).invoke(schem,tag);
    Class<?> fn=Class.forName("kotlin.jvm.functions.Function1");
    Object callback=Proxy.newProxyInstance(fn.getClassLoader(),new Class[]{fn},(o,m,a)->{if(m.getName().equals("invoke")){ship=((List<?>)a[0]).get(0);VsPhysics.setStatic(ship,true);log("PLACED ship="+VsPhysics.shipId(ship));}return Class.forName("kotlin.Unit").getField("INSTANCE").get(null);});
    for(Method method:Class.forName("net.spaceeye.vmod.schematic.VModShipSchematicV2Kt").getMethods())if(method.getName().equals("placeAt")){
     Object ok=method.invoke(null,schem,level,p,p.m_20148_(),new Vector3d(0,HIGH?3000:1200,0),new Quaterniond(),callback);log("PLACE queued="+ok);
    }
   }
   if(ship!=null && !mounted && age%10==0){
    Object loaded=VsPhysics.loadedShipById(level,VsPhysics.shipId(ship));if(loaded==null)return;ship=loaded;
    var bounds=VsPhysics.localBounds(ship);if(bounds==null)return;
    for(BlockPos pos:BlockPos.m_121940_(new BlockPos((int)bounds.f_82288_,(int)bounds.f_82289_,(int)bounds.f_82290_),new BlockPos((int)bounds.f_82291_,(int)bounds.f_82292_,(int)bounds.f_82293_))){
     var state=level.m_8055_(pos);String id=BuiltInRegistries.f_256975_.m_7981_(state.m_60734_()).toString();
     if(id.equals("radaraddon:seatblock")) {seat=pos.m_7949_();state.m_60664_(level,p,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.m_82512_(seat),Direction.UP,seat,false));break;}
    }
    mounted=p.m_20202_()!=null; if(mounted){log("MOUNT seat="+seat+" vehicle="+p.m_20202_().m_20148_());photo=1;}
   }
   if(CONTACT && mounted && !started) flightbench.CarrierHullProbe.prepare(level,ship);
   if(mounted && !started && age>160 && age%20==0){
    VsPhysics.setStatic(ship,false);
    String error=CraftSessions.enable(p,false,100);
    if(error==null){started=true;log("MOUSE initial enabled");}else{lastError=error;log("WAIT "+error);VsPhysics.setStatic(ship,true);}
   }
   if(started){
    flight++;if(flight<STOP && !CraftSessions.active(p))throw new IllegalStateException("Control lease unexpectedly ended");Vec3 v=VsPhysics.linearVelocity(ship);speed=Math.sqrt(v.f_82479_*v.f_82479_+v.f_82480_*v.f_82480_+v.f_82481_*v.f_82481_);
    if(HIGH && flight>=2800 && flight<3600 && VsPhysics.worldPos(ship).f_82480_<6000 && !diveRecovery){
     diveRecovery=true;log("DIVE recovery target level y="+VsPhysics.worldPos(ship).f_82480_);
    }
    if(CONTACT) flightbench.CarrierHullProbe.tick(level,p,ship,flight,speed);
    if(speed>=400)above400++;if(speed>=500)above500++;
    if(flight%5==0)log("TRACK t="+flight+" mps="+speed+" vx="+v.f_82479_+" vy="+v.f_82480_+" vz="+v.f_82481_+" gate="+com.yourname.radaraddon.world.RiderChunkGate.fast(p)+" radius="+com.yourname.radaraddon.world.FlightChunkRadius.status(p)+" wallNs="+System.nanoTime()+" tickEventMs="+lastServerNs/1e6+" "+CraftSessions.diagnostic(p));
    if(flight==100 && flightbench.FlightRadarProbe.targetCell!=null){
     var cell=flightbench.FlightRadarProbe.targetCell;
     try{targetVoxelRead=VsPhysics.class.getMethod("probeShipVoxelVia",Object.class,long.class,int.class,int.class,int.class).invoke(null,ship,flightbench.FlightRadarProbe.targetShip,cell.m_123341_(),cell.m_123342_(),cell.m_123343_());}
     catch(NoSuchMethodException baseline){log("STATIC_TARGET_READ unavailable-in-baseline");}
    }
    if((flight==120||flight==160)&&targetVoxelRead!=null)log("STATIC_TARGET_READ t="+flight+" result="+targetVoxelRead.getClass().getMethod("result").invoke(targetVoxelRead));
    if(flight==160&&"true".equalsIgnoreCase(System.getenv("F15_JFR"))){
     recording=new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));recording.setMaxSize(256L*1024*1024);recording.start();log("JFR started; diagnostic run");}
    if(flight==160){if(speed<5)throw new IllegalStateException("No powered flight");photo=2;}
    if(flight==540||flight==940||flight==1340||flight==1740||flight==2140)photo=10+flight/400;
    if(!HIGH&&flight==960){CraftSessions.speed(p,180);log("SPEED 180");}
    if(NEUTRAL&&flight==1000){CraftSessions.enable(p,true,350);CraftSessions.speed(p,350);log("NEUTRAL surfaces/vector, native throttle speed350 remains");}
    if(HIGH&&(flight==800||flight==1600||flight==2400||flight==3200)){
     double request=flight==800?350:flight==1600?450:flight==2400?550:600;
     CraftSessions.speed(p,request);log("SPEED "+request);
    }
    if(HIGH&&flight%400==395)photo=20+flight/400;
    if(flight==STOP){photo=99;CraftSessions.stop(p);log("OFF "+CraftSessions.status(p));}
    if(flight==END){if(VsPhysics.worldPos(ship).f_82480_<300)throw new IllegalStateException("Flight hit terrain");
     if(HIGH&&!NEUTRAL&&(above400<400||above500<400))throw new IllegalStateException("INCOMPLETE high-speed sample counts: "+above400+","+above500);
     done=true;log("END above400="+above400+" above500="+above500);}
   }
   if(age>END+800)throw new IllegalStateException("Startup timeout "+lastError);
  }catch(Throwable ex){ex.printStackTrace();log("ERROR "+ex);error=true;done=true;}
 }
 static Object targetVoxelRead;
 static int lastSegment=-1;
 static int lastPhoto;static boolean exiting;
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){
  if(e.phase!=TickEvent.Phase.END || !flightbench.FlightRadarProbe.done)return;var mc=Minecraft.m_91087_();
  try { if(mc.f_91074_!=null && mc.f_91074_.m_20202_()!=null){
   mc.f_91066_.m_92157_(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
   if(flight==0){mc.f_91074_.m_146926_(0);mc.f_91074_.m_146922_(0);}
   // Only the same world target consumed by real mouse input is changed; no ship state/forces are written.
   int segment=HIGH?flight/400:flight<160?0:flight<560?1:flight<960?2:flight<1360?3:flight<1760?4:5;
   if(HIGH && diveRecovery && segment>=7 && segment<9)segment=9;
   if(started&&segment!=lastSegment){
    var field=CraftClient.class.getDeclaredField("aim");field.setAccessible(true);
    CraftAim target=(CraftAim)field.get(null);
    if(HIGH)target.set(segment<3?0:segment<5?-70:segment<7?0:segment<9?70:0,segment==5||segment==6?-89:segment==7||segment==8?89:0);
    else target.set(segment==1?-70:segment==2?40:segment==3?40:segment==4?-30:0,segment==2?-12:0);
    var ready=CraftClient.class.getDeclaredField("aimReady");ready.setAccessible(true);ready.setBoolean(null,true);
    lastSegment=segment;log("TARGET segment="+segment+" yaw="+target.yaw()+" pitch="+target.pitch());photo=segment+1;
   }
   HudInputCheck.tick();
   if(HIGH&&flight>=4000&&flight<STOP&&flight%12==0&&!directThrottle){
    // Real client wheel input path: request approximately 30%, no ship or actuator state write.
    var stateField=CraftClient.class.getDeclaredField("state");stateField.setAccessible(true);
    CraftStatePacket state=(CraftStatePacket)stateField.get(null);
    if(state!=null){var wheelField=CraftClient.class.getDeclaredField("wheel");wheelField.setAccessible(true);
     int steps=(int)Math.round((.30-state.throttle())/.05);
     if(steps==0&&state.speed()==0&&wheelAttempts>0){directThrottle=true;log("DIRECT accepted throttle="+state.throttle());}
     else{int sent=Math.max(-8,Math.min(8,steps==0?1:steps));wheelField.setDouble(null,sent);
      wheelAttempts++;log("DIRECT wheelSteps="+sent+" priorThrottle="+state.throttle());}}
   }
  }
  }catch(Exception ex){log("CLIENT ERROR "+ex);error=true;done=true;}
  if(Files.exists(OUT.resolve("stop.request"))){error=true;done=true;}
  if(done&&!exiting){exiting=true;try{
   if(recording!=null){recording.stop();recording.dump(OUT.resolve("craft-control.jfr"));recording.close();}
   try(var writer=Files.newBufferedWriter(OUT.resolve("craft-frames.csv"))){writer.write("flightTick,frameNs,serverEventSpanNs,mps\n");
    for(int i=0;i<frameCount;i++)writer.write(frameTick[i]+","+frameNs[i]+","+serverNs[i]+","+frameSpeed[i]+"\n");}
   Files.writeString(OUT.resolve("session.txt"),"result="+(error || CONTACT && (flightbench.FlightRadarProbe.failed || !flightbench.CarrierHullProbe.passed)?"INCOMPLETE":"END")+"\nflight="+flight+"\nabove400="+above400+"\nabove500="+above500+"\n");
  }catch(Exception ex){throw new RuntimeException(ex);}mc.m_91395_();}
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
  if(e.phase!=TickEvent.Phase.END)return;
  try{HudInputCheck.frame();}catch(Exception ex){log("HUD_CHECK ERROR "+ex);error=true;}
  long now=System.nanoTime();if(started&&!done&&lastFrame!=0&&frameCount<frameNs.length){
   frameNs[frameCount]=now-lastFrame;serverNs[frameCount]=lastServerNs;frameTick[frameCount]=flight;frameSpeed[frameCount]=speed;frameCount++;}
  lastFrame=now;
  if(photo==0 || photo==lastPhoto)return;lastPhoto=photo;
  var mc=Minecraft.m_91087_();Screenshot.m_92295_(OUT.toFile(),"f15-"+photo+".png",mc.m_91385_(),m->{});
 }
}
