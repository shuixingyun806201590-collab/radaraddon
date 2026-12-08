package radarbench;
import java.nio.file.*;import java.util.*;
import net.minecraft.client.Minecraft;import net.minecraft.core.*;import net.minecraft.resources.ResourceLocation;import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.common.Mod;import net.minecraftforge.event.TickEvent;import net.minecraftforge.eventbus.api.SubscribeEvent;import net.minecraftforge.registries.ForgeRegistries;
import com.yourname.radaraddon.vs2.*;import com.yourname.radaraddon.block.entity.*;import com.yourname.radaraddon.radar.*;
@Mod("hsebenchprobe") @Mod.EventBusSubscriber(modid="hsebenchprobe")
public class RadarAcceptance {
 static final Path OUT=Path.of(System.getProperty("transition.out"));static int tick,index=-1,start,first=-1,stable=-1;static Object target;static AirborneRadarBlockEntity radar;static boolean done,failed,exiting,requested;static int passed;
 static final String[] IDs={"sapfir_23","n001","zhuk_me","n011m_bars","n035_irbis","n036_byelka","n036_byelka","n036_byelka"};
 static final BlockPos CONSOLE=new BlockPos(0,250,2),ANT=new BlockPos(0,250,0);
 static void log(String s)throws Exception{Files.writeString(OUT.resolve("radar-acceptance.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent ev){if(done||ev.phase!=TickEvent.Phase.END)return;var l=ev.getServer().m_129783_();if(l.m_6907_().isEmpty())return;try{
  tick++;var player=l.m_6907_().get(0);if(tick==20){player.m_143403_(net.minecraft.world.level.GameType.CREATIVE);for(int x=1;x<=3;x++)for(int z=2;z<=4;z++)l.m_46597_(new BlockPos(x,250,z),ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft:stone")).m_49966_());player.m_6021_(2,251,3);l.m_8615_(6000);
   byte[] raw=Files.readAllBytes(Path.of("D:/CodexBuilds/f15-control-1206/F15C AC0.vschem"));
   var tag=net.minecraft.nbt.NbtIo.m_128939_(new java.io.ByteArrayInputStream(raw,55,raw.length-55));
   Class<?> cls=Class.forName("net.spaceeye.vmod.schematic.VModShipSchematicV2");Object schem=cls.getConstructor().newInstance();
   for(String method:List.of("deserializeShipData","deserializeExtraData","deserializeBlockPalette","deserializeGridDataInfo","deserializeExtraBlockData","deserializeEntityData"))cls.getMethod(method,net.minecraft.nbt.CompoundTag.class).invoke(schem,tag);
   Class<?> fn=Class.forName("kotlin.jvm.functions.Function1");
   Object cb=java.lang.reflect.Proxy.newProxyInstance(fn.getClassLoader(),new Class[]{fn},(o,m,a)->{if(m.getName().equals("invoke")){target=((List<?>)a[0]).get(0);VsPhysics.setStatic(target,true);log("TARGET_READY id="+VsPhysics.shipId(target));}return Class.forName("kotlin.Unit").getField("INSTANCE").get(null);});
   for(var m:Class.forName("net.spaceeye.vmod.schematic.VModShipSchematicV2Kt").getMethods())if(m.getName().equals("placeAt"))m.invoke(null,schem,l,player,player.m_20148_(),new org.joml.Vector3d(0,270,-120),new org.joml.Quaterniond(),cb);

  }
  if(tick<160 || target==null){if(tick>2000)throw new IllegalStateException("target setup timeout");return;}
  target=VsPhysics.shipById(l,VsPhysics.shipId(target)); if(target==null)throw new IllegalStateException("live target missing"); if(!VsPhysics.setStatic(target,true))throw new IllegalStateException("target freeze failed");
  if(index<0 || tick-start>=400){
   if(index>=0){boolean ok=index==7?first<0:first>=0 && stable>=0;passed+=ok?1:0;failed|=!ok;log("RESULT index="+index+" model="+IDs[index]+" first="+first+" stable="+stable+" pass="+ok);}
   if(++index>=IDs.length){done=true;log("END passed="+passed+"/"+IDs.length);return;}
   start=tick;first=stable=-1;requested=false;var air=ForgeRegistries.BLOCKS.getValue(new ResourceLocation("minecraft:air")).m_49966_();l.m_46597_(CONSOLE,air);l.m_46597_(ANT,air);
   l.m_46597_(CONSOLE,ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon:airborne_radar")).m_49966_());
   l.m_46597_(ANT,ForgeRegistries.BLOCKS.getValue(new ResourceLocation("radaraddon:"+IDs[index])).m_49966_());
   radar=(AirborneRadarBlockEntity)l.m_7702_(CONSOLE);var antenna=(AesaArrayBlockEntity)l.m_7702_(ANT);antenna.addConsoleUser(CONSOLE);radar.setAntennaBind(ANT,false);radar.setPowered(true);radar.setHeadTrackEnabled(true,player.m_20148_());
   var bore=antenna.boresightWorld();double heading=Math.atan2(bore.f_82479_,bore.f_82481_)+Math.toRadians(index==6?110:index==7?130:0);
   if(!VsPhysics.teleportPose(l,target,new Vec3(Math.sin(heading)*120,270,Math.cos(heading)*120),new org.joml.Quaterniond()))throw new IllegalStateException("target position");
   VsPhysics.setStatic(target,true);
   log("CASE "+index+" bore="+bore+" target="+VsPhysics.worldPos(target));
  }
  var obs=radar.getRadarObservation(VsPhysics.shipId(target));int dt=tick-start;
  if(obs!=null && first<0)first=dt;
  if(obs!=null){if(!requested){radar.lock(VsPhysics.shipId(target),l,player);requested=radar.getRadarLockedShipIds().contains(VsPhysics.shipId(target));}if(radar.hasSettledRadarLock(VsPhysics.shipId(target))&&stable<0)stable=dt;}
  if(dt==1)AirborneRadarDiagnostics.start(player.m_20203_(),VsPhysics.shipId(target));
  if(dt%40==0)log("SAMPLE index="+index+" dt="+dt+" target="+VsPhysics.worldPos(target)+" player="+player.m_20182_()+" gate="+SensorTickGate.shouldRun(l,CONSOLE)+" rf="+radar.isRfReady()+" profile="+radar.getRadarProfile().id+" angles="+radar.getScanAzHalf()+","+radar.getScanElHalf()+" obs="+(obs==null?"none":"age="+obs.observationAgeTicks+" state="+obs.captureState+" quality="+obs.quality+" margin="+obs.echoMargin)+" locks="+radar.getRadarLockedShipIds());
 }catch(Throwable e){failed=true;done=true;try{log("ERROR "+e);StringBuilder s=new StringBuilder();for(var f:e.getStackTrace())s.append(f).append("\n");log(s.toString());}catch(Exception ignored){}}}
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END||!done||exiting)return;exiting=true;try{Files.writeString(OUT.resolve("session.txt"),"result="+(failed?"INCOMPLETE":"END")+"\npassed="+passed+"\n");}catch(Exception ex){throw new RuntimeException(ex);}Minecraft.m_91087_().m_91395_();}
}
