package weatherbench;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import com.yourname.radaraddon.weather.*;
@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class WeatherBench {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static volatile int age;static volatile boolean finished;static double x,z;static int photo;static long started;
 static void log(String s){try{Files.writeString(OUT.resolve("weather.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){throw new RuntimeException(e);}}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
  if(e.phase!=TickEvent.Phase.END||finished)return;
  var level=e.getServer().m_129783_();if(level.m_6907_().isEmpty())return;var player=level.m_6907_().get(0);
  try{
   age++;if(age==1){started=System.nanoTime();log("START");}
   if(age==20){
    WeatherSample w=new WeatherSample();double best=-1;
    for(int ix=-16;ix<=16;ix++)for(int iz=-16;iz<=16;iz++){RegionalWeatherField.sample(level.m_46467_(),0,ix*1500,iz*1500,w);double score=w.storm*w.rain;if(score>best){best=score;x=ix*1500;z=iz*1500;}}
    level.m_8615_(6000);player.m_143403_(net.minecraft.world.level.GameType.SPECTATOR);player.m_6021_(x,160,z);player.m_146922_(0);player.m_146926_(-8);log("STORM station="+x+",160,"+z+" score="+best);
   }
   if(age==300){player.m_6021_(x,3500,z);player.m_146926_(12);}
   if(age==500){com.yourname.radaraddon.munitions.WeaponSpectacle.visualOnly(level,x,3500,z+450,(byte)0,36);log("NUKE above cloud");}
   if(age==600||age==850){var t=com.yourname.radaraddon.weather.server.RegionalWeatherServer.timeline(level);if(t!=null)t.clear();log("RESET weather impulse for independent visibility case");}
   if(age==650){player.m_146926_(45);}
   if(age==700){com.yourname.radaraddon.munitions.WeaponSpectacle.visualOnly(level,x,2400,z+1000,(byte)0,36);log("NUKE in cloud");}
   if(age==900){com.yourname.radaraddon.munitions.WeaponSpectacle.visualOnly(level,x,800,z+2000,(byte)0,36);log("NUKE behind cloud");}
   if(age==1250){finished=true;log("END ticks="+age+" seconds="+(System.nanoTime()-started)/1e9);}
  }catch(Throwable ex){ex.printStackTrace();log("ERROR "+ex);finished=true;}
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
  if(e.phase!=TickEvent.Phase.END||age<1)return;var mc=Minecraft.m_91087_();if(mc.f_91073_==null||mc.f_91074_==null)return;
  try{
   int[] marks={60,150,280,400,490,510,530,590,680,710,740,800,910,940,1050,1200};
   if(photo<marks.length&&age>=marks[photo]){
    String name="scene-"+photo+"-"+age;photo++;
    try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve(name+".png"));}
    var rr=Class.forName("com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer");
    var uf=rr.getDeclaredField("UNPACK");uf.setAccessible(true);var unpack=uf.get(null);var vf=unpack.getClass().getDeclaredField("values");vf.setAccessible(true);var bf=unpack.getClass().getDeclaredField("buffer");bf.setAccessible(true);
    var wp=Class.forName("com.yourname.radaraddon.client.WeatherParticlePass");var tf=wp.getDeclaredField("TRACKED");tf.setAccessible(true);var ff=wp.getDeclaredField("frame");ff.setAccessible(true);long current=ff.getLong(null);int queued=0;var tracked=(java.util.Map<?,?>)tf.get(null);for(Object stamp:tracked.values()){var f=stamp.getClass().getDeclaredField("frame");f.setAccessible(true);if(f.getLong(stamp)==current)queued++;}
    log(name+" cameraPitch="+mc.f_91074_.m_146909_()+" cameraYaw="+mc.f_91074_.m_146908_());
    log(name+" nativeTracked="+tracked.size()+" nativeQueuedThisFrame="+queued+" dayTime="+mc.f_91073_.m_46468_());
    log(name+" priorUnpack="+java.util.Arrays.toString((int[])vf.get(unpack))+" priorPbo="+bf.get(unpack));
    log(name+" cloud="+com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()+" cloudFrames="+com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.renderedFrames()+" weatherReady="+com.yourname.radaraddon.weather.client.WeatherClientState.ready()+" gl="+org.lwjgl.opengl.GL11.glGetError());
   }
  }catch(Throwable ex){log("FRAME_ERROR "+ex);finished=true;}
 }
 static boolean saved;
 static void aimClient(){var mc=Minecraft.m_91087_();if(mc.f_91074_!=null&&age>=20){mc.f_91074_.m_146922_(0);mc.f_91074_.m_146926_(age>=850?54:age>=650?48:age>=300?12:-8);}}
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END)return;aimClient();if(Files.exists(OUT.resolve("stop.request")))finished=true;if(!finished||saved)return;saved=true;try{Files.writeString(OUT.resolve("session.txt"),"result=SMOKE_FINISHED\n");}catch(Exception ex){throw new RuntimeException(ex);}Minecraft.m_91087_().m_91395_();}
}
