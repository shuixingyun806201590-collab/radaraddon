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
    player.m_143403_(net.minecraft.world.level.GameType.SPECTATOR);player.m_6021_(x,160,z);player.m_146922_(0);player.m_146926_(-8);log("STORM station="+x+",160,"+z+" score="+best);
   }
   if(age==300){player.m_6021_(x,600,z);player.m_146926_(-8);}
   if(age==500){com.yourname.radaraddon.munitions.WeaponSpectacle.visualOnly(level,x,650,z+450,(byte)0,36);log("NUKE near cloud");}
   if(age==700){com.yourname.radaraddon.munitions.WeaponSpectacle.visualOnly(level,x+450,650,z+2400,(byte)0,36);log("NUKE far cloud");}
   if(age==1050){finished=true;log("END ticks="+age+" seconds="+(System.nanoTime()-started)/1e9);}
  }catch(Throwable ex){ex.printStackTrace();log("ERROR "+ex);finished=true;}
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
  if(e.phase!=TickEvent.Phase.END||age<1)return;var mc=Minecraft.m_91087_();if(mc.f_91073_==null||mc.f_91074_==null)return;
  try{
   int[] marks={60,150,280,400,490,530,590,740,800,950};
   if(photo<marks.length&&age>=marks[photo]){
    String name="scene-"+photo+"-"+age;photo++;
    try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve(name+".png"));}
    var rr=Class.forName("com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer");
    var uf=rr.getDeclaredField("UNPACK");uf.setAccessible(true);var unpack=uf.get(null);var vf=unpack.getClass().getDeclaredField("values");vf.setAccessible(true);var bf=unpack.getClass().getDeclaredField("buffer");bf.setAccessible(true);
    log(name+" priorUnpack="+java.util.Arrays.toString((int[])vf.get(unpack))+" priorPbo="+bf.get(unpack));
    log(name+" cloud="+com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.active()+" cloudFrames="+com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.renderedFrames()+" weatherReady="+com.yourname.radaraddon.weather.client.WeatherClientState.ready()+" gl="+org.lwjgl.opengl.GL11.glGetError());
   }
  }catch(Throwable ex){log("FRAME_ERROR "+ex);finished=true;}
 }
 static boolean saved;
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END)return;if(Files.exists(OUT.resolve("stop.request")))finished=true;if(!finished||saved)return;saved=true;try{Files.writeString(OUT.resolve("session.txt"),"result=SMOKE_FINISHED\n");}catch(Exception ex){throw new RuntimeException(ex);}Minecraft.m_91087_().m_91395_();}
}
