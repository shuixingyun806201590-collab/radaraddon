package flightperf;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.testflight.craft.CraftSessions;
import com.yourname.radaraddon.testflight.craft.CraftAim;
import com.yourname.radaraddon.testflight.craft.client.CraftClient;
import com.yourname.radaraddon.campaign.CampaignPacTest;
import com.yourname.radaraddon.campaign.CampaignSavedData;
import java.nio.file.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3d;
import org.joml.Quaterniond;

/** Disposable full-pack test. Real blueprint, Craft inputs, campaign and missiles; no sensor/physics stubs. */
@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe")
public class FlightPerfProbe {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final boolean PAC_FULL="pac-full".equals(System.getenv("FLIGHT_CASE"));
 static final boolean PAC=PAC_FULL||"pac".equals(System.getenv("FLIGHT_CASE"));
 static final boolean INLAND="inland".equals(System.getenv("FLIGHT_CASE"));
 static final boolean VALIDATE_HEIGHT="1".equals(System.getenv("FLIGHT_VALIDATE_HEIGHT"));
 static boolean heightValidated;
 static final boolean VALIDATE_ICONS="1".equals(System.getenv("FLIGHT_VALIDATE_ICONS"));
 static volatile boolean iconsValidated;
 static final boolean DH_DIAGNOSTICS="1".equals(System.getenv("FLIGHT_DH_DIAGNOSTICS"));
 static int dhLastPhoto;
 // Inside the actual frozen campaign polygon; 126/128 sampled circle columns are absent from the saved region headers.
 static final double X=PAC?9561:INLAND?20000:4068,Z=PAC?13295:INLAND?9000:9519,Y=PAC||INLAND?290:230;
 static final int STOP=2200;
 static volatile int age,flight;static volatile boolean started,done,error;static volatile Object ship;
 static boolean mounted,setup;static int setupAge;static volatile double speed;static long serverStart,serverCpuStart;static volatile long serverNs;
 static final long[] frames=new long[60000],ends=new long[60000],frameCpus=new long[60000];static final int[] ticks=new int[60000];
 static int count;static long lastFrame,lastCpu;static boolean exiting,photo;static jdk.jfr.Recording recording;
 static final long[] serverTimes=new long[STOP+1],serverEnds=new long[STOP+1];
 static final long[] serverCpuTimes=new long[STOP+1],serverCpuEnds=new long[STOP+1];
 static void log(String text){try{Files.writeString(OUT.resolve("flight.txt"),text+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(IOException e){throw new UncheckedIOException(e);}}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
  if(done)return;
  if(e.phase==TickEvent.Phase.START){serverStart=System.nanoTime();serverCpuStart=FlightStallMonitor.cpu();return;}
  serverNs=System.nanoTime()-serverStart;
  long serverCpuEnd=FlightStallMonitor.cpu();
  var server=e.getServer();var level=server.m_129783_();
  ServerPlayer p=level.m_6907_().stream().filter(player->!(player instanceof net.minecraftforge.common.util.FakePlayer)&&"HseBench".equals(player.m_36316_().getName())).findFirst().orElse(null);
  if(p==null)return;
  try{
   age++;
   if(PAC&&age==1){var source=(net.minecraft.commands.CommandSourceStack)p.getClass().getMethod("m_20203_").invoke(p);log("PAC_RESET result="+CampaignPacTest.start(source));}
   if(PAC&&!setup&&!CampaignSavedData.get(level).pacTestReset)CampaignSavedData.get(level).paused=true;
   if(!setup&&age>=40&&(!PAC||!CampaignSavedData.get(level).pacTestReset)){
    setup=true;setupAge=age;
    log("SETUP case="+(PAC?"pac":INLAND?"inland":"low")+" player="+p.m_36316_()+" class="+p.getClass().getName()+" world="+level.m_46472_()+" position="+X+","+Y+","+Z);
    p.m_143403_(net.minecraft.world.level.GameType.CREATIVE);p.m_6021_(X,Y+30,Z);server.m_6846_().m_5749_(p.m_36316_());
    if(PAC){CampaignSavedData.get(level).config.set("tor_range",500);for(int cx=(8861>>4)-3;cx<=(8861>>4)+3;cx++)for(int cz=(13295>>4)-3;cz<=(13295>>4)+3;cz++)level.m_8602_(cx,cz,true);log("FIXTURE PAC: node 49 chunks resident; TOR range=500 during warmup; combined="+PAC_FULL+"; disposable world only, PAC/radar/ammo/damage unchanged");}
    byte[] raw=Files.readAllBytes(Path.of("D:/CodexBuilds/f15-control-1206/F15C AC0.vschem"));
    CompoundTag tag=NbtIo.m_128939_(new ByteArrayInputStream(raw,55,raw.length-55));
    Class<?> cls=Class.forName("net.spaceeye.vmod.schematic.VModShipSchematicV2");Object schem=cls.getConstructor().newInstance();
    for(String method:List.of("deserializeShipData","deserializeExtraData","deserializeBlockPalette","deserializeGridDataInfo","deserializeExtraBlockData","deserializeEntityData"))cls.getMethod(method,CompoundTag.class).invoke(schem,tag);
    Class<?> fn=Class.forName("kotlin.jvm.functions.Function1");
    Object callback=Proxy.newProxyInstance(fn.getClassLoader(),new Class[]{fn},(o,m,a)->{if(m.getName().equals("invoke")){ship=((List<?>)a[0]).get(0);VsPhysics.setStatic(ship,true);log("PLACED ship="+VsPhysics.shipId(ship));}return Class.forName("kotlin.Unit").getField("INSTANCE").get(null);});
    for(Method m:Class.forName("net.spaceeye.vmod.schematic.VModShipSchematicV2Kt").getMethods())if(m.getName().equals("placeAt"))m.invoke(null,schem,level,p,p.m_20148_(),new Vector3d(X,Y,Z),new Quaterniond(),callback);
   }
   if(ship!=null&&!started){Object live=VsPhysics.loadedShipById(level,VsPhysics.shipId(ship));if(live!=null){ship=live;VsPhysics.setStatic(ship,true);}}
   if(ship!=null&&!mounted&&age%10==0){
    var bounds=VsPhysics.localBounds(ship);if(bounds==null)return;
    for(BlockPos pos:BlockPos.m_121940_(new BlockPos((int)bounds.f_82288_,(int)bounds.f_82289_,(int)bounds.f_82290_),new BlockPos((int)bounds.f_82291_,(int)bounds.f_82292_,(int)bounds.f_82293_))){
     var state=level.m_8055_(pos);
     if("radaraddon:seatblock".equals(BuiltInRegistries.f_256975_.m_7981_(state.m_60734_()).toString())){state.m_60664_(level,p,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.m_82512_(pos),Direction.UP,pos,false));break;}
    }
    mounted=p.m_20202_()!=null;if(mounted)log("MOUNTED");
   }
   if(VALIDATE_HEIGHT&&mounted&&!started&&!heightValidated){
    if(FlightHeightValidation.result==null)FlightHeightValidation.start(level);
    if(!FlightHeightValidation.result.isDone())return;
    log(FlightHeightValidation.result.join());heightValidated=true;
   }
   // Start recording while stationary: first-use JFR work must not consume an active control lease.
   if(mounted&&!started&&recording==null&&age-setupAge>=160){recording=new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));recording.setMaxSize(256L*1024*1024);recording.enable("jdk.ZAllocationStall").withThreshold(java.time.Duration.ZERO);recording.start();log("JFR_WARM ns="+System.nanoTime());}
   if(mounted&&!started&&recording!=null&&age-setupAge>=320&&age%20==0&&(!VALIDATE_ICONS||iconsValidated)&&(!PAC||!CampaignSavedData.get(level).pacTestReset)){
    VsPhysics.setStatic(ship,false);String why=CraftSessions.enable(p,false,100);
    if(why==null){started=true;log("FLIGHT_BEGIN epoch="+java.time.Instant.now()+" ns="+System.nanoTime());}else{VsPhysics.setStatic(ship,true);log("WAIT "+why);}
   }
   if(started){
    flight++;serverTimes[flight]=serverNs;serverEnds[flight]=System.nanoTime();serverCpuTimes[flight]=serverCpuEnd-serverCpuStart;serverCpuEnds[flight]=serverCpuEnd;Vec3 v=VsPhysics.linearVelocity(ship);speed=v.m_82553_();
    if(flight<STOP&&!CraftSessions.active(p))throw new IllegalStateException("Control lease ended at "+flight);
    if(flight==160)log("MEASURE_BEGIN ns="+System.nanoTime());
    if(PAC&&flight==300){var data=CampaignSavedData.get(level);if(PAC_FULL)data.config.set("tor_range",2500);data.paused=false;log("BATTLE_BEGIN node="+data.pacTestNode+" combined="+PAC_FULL);}
    if(flight%20==0){int missiles=0;for(var entity:level.m_8583_())if(entity instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity)missiles++;
     log("TRACK t="+flight+" ns="+System.nanoTime()+" pos="+VsPhysics.worldPos(ship)+" speed="+speed+" vy="+v.f_82480_+" serverMs="+serverNs/1e6+" missiles="+missiles+" "+CraftSessions.diagnostic(p));}
    if(PAC&&flight%100==0){var data=CampaignSavedData.get(level);var node=data.nodes.get(data.pacTestNode);if(node!=null)log("NODE placed="+node.placed+" disabled="+node.disabled+" fireWhy="+node.fireWhy+" lock="+node.lockShip);for(var unit:data.units.values())if(unit.node==data.pacTestNode)log("UNIT kind="+unit.kind+" hp="+unit.hp+" ammo="+unit.ammo+" pos="+unit.pos+" repr="+unit.representation+" why="+unit.diagnostic);}
    if(flight>=STOP){CraftSessions.stop(p);done=true;log("END");}
   }
   if(!started&&(setup?age-setupAge>800:age>2400))throw new IllegalStateException("Preparation timeout");
  }catch(Throwable t){log("ERROR "+t);t.printStackTrace();error=true;done=true;}
 }
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){
  if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.m_91087_();
  try{
   if(mc.f_91074_!=null){mc.f_91066_.m_92157_(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
    if(started&&!done&&flight%4==0){
     var aimField=CraftClient.class.getDeclaredField("aim");aimField.setAccessible(true);CraftAim aim=(CraftAim)aimField.get(null);
     Vec3 v=VsPhysics.linearVelocity(ship);double altitude=VsPhysics.worldPos(ship).f_82480_;
     float pitch=(float)Math.max(-10,Math.min(10,(altitude-Y)*.15+v.f_82480_*.4));
     // Approximately 700m radius continuous turns at 100m/s, not a straight flight benchmark.
     float yaw=(float)(Math.max(0,flight-160)*.40);
     if(PAC){Vec3 pos=VsPhysics.worldPos(ship);double dx=pos.f_82479_-8861,dz=pos.f_82481_-13295,r=Math.hypot(dx,dz),error=Math.max(-1,Math.min(1,(r-700)/700));yaw=(float)Math.toDegrees(Math.atan2(dz+dx*error,dx-dz*error));}
     if(flight%100==0){
      log("CAMERA player="+mc.f_91074_.m_36316_().getName()+" vehicle="+mc.f_91074_.m_20202_()+" pos="+mc.f_91074_.m_20182_());
      if(DH_DIAGNOSTICS){
       Class<?> wrapper=Class.forName("loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.minecraft.MinecraftClientWrapper");
       Object api=wrapper.getField("INSTANCE").get(null);
       log("DH_POSITION t="+flight+" block="+mc.f_91074_.m_20183_()+" chunk="+mc.f_91074_.m_146902_()+" dhBlock="+wrapper.getMethod("getPlayerBlockPos").invoke(api)+" dhChunk="+wrapper.getMethod("getPlayerChunkPos").invoke(api)+" ship="+VsPhysics.worldPos(ship));
       Class<?> render=Class.forName("loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.minecraft.MinecraftRenderWrapper");
       log("DH_CAMERA t="+flight+" pos="+render.getMethod("getCameraExactPosition").invoke(render.getField("INSTANCE").get(null)));
      }
     }
     aim.set(yaw,pitch);var ready=CraftClient.class.getDeclaredField("aimReady");ready.setAccessible(true);ready.setBoolean(null,true);
    }
   }
   if(Files.exists(OUT.resolve("stop.request"))){error=true;done=true;}
   if(done&&!exiting){exiting=true;
    FlightGpuCapture.finish();
    if(recording!=null){recording.stop();recording.dump(OUT.resolve("flight.jfr"));recording.close();}
    try(var writer=Files.newBufferedWriter(OUT.resolve("frames.csv"))){writer.write("flightTick,frameNs,endNs,cpuNs\n");for(int i=0;i<count;i++)writer.write(ticks[i]+","+frames[i]+","+ends[i]+","+frameCpus[i]+"\n");}
    try(var writer=Files.newBufferedWriter(OUT.resolve("ticks.csv"))){writer.write("flightTick,tickNs,endNs,cpuNs,endCpuNs\n");for(int i=1;i<=Math.min(flight,STOP);i++)writer.write(i+","+serverTimes[i]+","+serverEnds[i]+","+serverCpuTimes[i]+","+serverCpuEnds[i]+"\n");}
    Files.writeString(OUT.resolve("session.txt"),"result="+(error?"INCOMPLETE":"END")+"\nflight="+flight+"\n");mc.m_91395_();
   }
  }catch(Throwable t){log("CLIENT_ERROR "+t);t.printStackTrace();error=true;done=true;}
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
  if(VALIDATE_ICONS&&e.phase==TickEvent.Phase.END&&mounted&&!started&&!done&&!iconsValidated){
   try{iconsValidated=FlightIconValidation.tick(OUT);if(iconsValidated)log("ICON_VALIDATION_PASS");}
   catch(Throwable t){log("CLIENT_ERROR icon validation "+t);t.printStackTrace();error=true;done=true;}
  }
  if(DH_DIAGNOSTICS&&e.phase==TickEvent.Phase.END&&started&&!done&&flight>=600&&flight/600>dhLastPhoto){dhLastPhoto=flight/600;var mc=Minecraft.m_91087_();net.minecraft.client.Screenshot.m_92295_(OUT.toFile(),"dh-flight-"+flight+".png",mc.m_91385_(),message->log("DH_SCREENSHOT "+message.getString()));}
  if(e.phase!=TickEvent.Phase.END)return;long now=System.nanoTime(),cpu=FlightStallMonitor.cpu();FlightStallMonitor.frame(now);
  try{FlightGpuCapture.frame();}catch(Exception failure){log("CLIENT_ERROR GPU timing "+failure);failure.printStackTrace();error=true;done=true;}
  if(started&&!photo&&flight>=100){photo=true;var mc=Minecraft.m_91087_();net.minecraft.client.Screenshot.m_92295_(OUT.toFile(),"flight.png",mc.m_91385_(),message->log("SCREENSHOT "+message.getString()));}
  if(started&&!done&&flight>=160&&lastFrame!=0&&count<frames.length){frames[count]=now-lastFrame;frameCpus[count]=cpu-lastCpu;ends[count]=now;ticks[count]=flight;count++;}lastFrame=now;lastCpu=cpu;
 }
}
