package weatherlifecycle;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.*;
import com.yourname.radaraddon.weather.server.RegionalWeatherServer;
@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class WeatherLifecycle {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final long START=System.nanoTime();static volatile int age;static volatile long born;
 static volatile boolean done,disconnectRequested;static volatile boolean disconnected,reopened,saved,initial,nether,returned,rejoined;
 static Object originalWorld;static int menuTicks,rejoinTicks;static String result="LIFECYCLE_FINISHED";
 static void log(String s){try{Files.writeString(OUT.resolve("weather-lifecycle.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception ex){throw new RuntimeException(ex);}}
 static void require(boolean b,String message){if(!b)throw new IllegalStateException(message);}
 static void cmd(net.minecraft.server.MinecraftServer server,String command){int n=server.m_129892_().m_230957_(server.m_129893_(),command);log("COMMAND result="+n+" "+command);require(n>0,"command failed");}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){if(e.phase!=TickEvent.Phase.END||done||e.getServer().m_6846_().m_11314_().isEmpty())return;
  try{age++;var server=e.getServer();var level=server.m_129783_();var player=server.m_6846_().m_11314_().get(0);
   if(age==20){((net.minecraft.world.level.storage.ServerLevelData)level.m_6106_()).m_6253_(100000);level.m_8615_(6000);player.m_143403_(net.minecraft.world.level.GameType.SPECTATOR);player.m_6021_(-15000,160,-16500);log("START main dimension");}
   if(age==100){born=level.m_46467_();RegionalWeatherServer.nuclear(level,-14800,700,-16500,36);RegionalWeatherServer.nuclear(level,-15300,650,-16400,48);log("EVENTS born="+born+" count="+RegionalWeatherServer.timeline(level).size());}
   if(age==400)cmd(server,"execute in minecraft:the_nether run teleport HseBench 0 120 0");
   if(age==700)cmd(server,"execute in minecraft:overworld run teleport HseBench -15000 160 -16500");
   if(age==1000){require(initial&&nether&&returned,"dimension witnesses incomplete");disconnectRequested=true;log("REQUEST normal save/disconnect");}
   if(rejoined&&rejoinTicks>=100){done=true;log("END normal reload and dimensions");}
  }catch(Throwable ex){result="ERROR";log("SERVER_ERROR "+ex);done=true;}
 }
 static Object field(Class<?> c,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f.get(null);}
 static void witness(String label,boolean enabled,int count)throws Exception{var mc=Minecraft.m_91087_();var level=mc.f_91073_;
  boolean ready=WeatherClientState.ready(),actual=RegionalWeatherAccess.enabled(level);var events=WeatherClientState.timeline().snapshot();
  require(ready&&actual==enabled&&events.length==count,label+" ready/enabled/events mismatch");
  boolean rainActive=com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer.active();int thunder=0;for(boolean q:(boolean[])field(StormThunderAudio.class,"queued"))if(q)thunder++;
  if(!enabled){require(!rainActive,"regional rain remained active outside overworld");require(thunder==0&&field(RegionalRainAudio.class,"sound")==null,"old audio crossed dimension");}
  log("AUDIO_WITNESS "+label+" queuedThunder="+thunder+" rainSource="+(field(RegionalRainAudio.class,"sound")!=null));
  for(var impulse:events)require(impulse.born()==born,label+" event restarted instead of retaining server birth");
  log("WITNESS "+label+" dimension="+level.m_46472_().m_135782_()+" ready="+ready+" enabled="+actual+" events="+events.length+" clientTick="+level.m_46467_()+" serverBorn="+born+" rainActive="+com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer.active());
 }
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.m_91087_();try{
  if(!initial&&age>=220&&age<400&&mc.f_91073_!=null&&WeatherClientState.ready()&&com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer.active()){witness("main-before",true,2);originalWorld=mc.f_91073_;initial=true;}
  if(!nether&&age>=520&&age<700&&mc.f_91073_!=null&&mc.f_91073_.m_46472_()==net.minecraft.world.level.Level.f_46429_&&WeatherClientState.ready()){witness("nether",false,0);nether=true;}
  if(!returned&&age>=820&&age<1000&&mc.f_91073_!=null&&mc.f_91073_.m_46472_()==net.minecraft.world.level.Level.f_46428_&&WeatherClientState.ready()&&com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer.active()){witness("main-return",true,2);returned=true;}
  if(disconnectRequested&&!disconnected){disconnected=true;mc.f_91073_.m_7462_();mc.m_91320_(new GenericDirtMessageScreen(Component.m_237113_("Weather test saving")));mc.m_91152_(new TitleScreen());log("DISCONNECTED normal menu path");}
  if(disconnected&&!reopened&&mc.f_91073_==null&&++menuTicks>=20){require(!WeatherClientState.ready()&&WeatherClientState.timeline().size()==0,"stale weather in menu");require(field(RegionalRainAudio.class,"sound")==null,"stale rain source in menu");log("MENU cleared weather/audio");reopened=true;Path world=Path.of(System.getProperty("transition.world")).toAbsolutePath().normalize();require(world.getFileName().toString().equals("Transition742011"),"not isolated world");mc.m_231466_().m_233133_(new TitleScreen(),world.getFileName().toString());log("REOPEN requested isolated world");}
  if(reopened&&mc.f_91073_!=null&&mc.f_91073_!=originalWorld&&WeatherClientState.ready()){
   if(++rejoinTicks==100){witness("reopen-fresh-server",true,0);rejoined=true;log("REJOIN no stale transient events; full server restart, not persistent-server late join");}}
  if(Files.exists(OUT.resolve("stop.request"))){result="STOPPED";done=true;}
  if(System.nanoTime()-START>900_000_000_000L){result="TIMEOUT";done=true;}
  if(done&&!saved){saved=true;Files.writeString(OUT.resolve("session.txt"),"result="+result+"\ninitial="+initial+"\nnether="+nether+"\nreturned="+returned+"\nrejoined="+rejoined+"\n");mc.m_91395_();}
 }catch(Throwable ex){result="ERROR";log("CLIENT_ERROR "+ex);done=true;}}
}
