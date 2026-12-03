package rainstyles;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import com.yourname.radaraddon.weather.*;
@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class RainStyles {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final double[] TARGET={.15,.5,.98};static final String[] NAME={"drizzle","moderate","heavy"};
 static volatile int age;static volatile boolean done;static int x,z,y=100,photo;static boolean saved,sized,audioDropped,audioChecked;static Object oldSound;static String result="STYLES_FINISHED";
 static void log(String s){try{Files.writeString(OUT.resolve("rain-styles.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){throw new RuntimeException(e);}}
 static void cmd(net.minecraft.server.level.ServerLevel l,String s){log("COMMAND result="+l.m_7654_().m_129892_().m_230957_(l.m_7654_().m_129893_(),s)+" "+s);}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){if(e.phase!=TickEvent.Phase.END||done)return;var l=e.getServer().m_129783_();if(l.m_6907_().isEmpty())return;var p=l.m_6907_().get(0);
  try{age++;int phase=(age-20)/500,within=(age-20)%500;
   if(age>=20&&phase<3&&within==0){WeatherSample s=new WeatherSample();double best=Double.POSITIVE_INFINITY;
    for(int ix=-16;ix<=16;ix++)for(int iz=-16;iz<=16;iz++){double error=0;for(int t=260;t<=440;t+=20){RegionalWeatherField.sample(100000+t,0,ix*1500,iz*1500,s);error=Math.max(error,Math.abs(s.rain-TARGET[phase]));}if(error<best){best=error;x=ix*1500;z=iz*1500;}}
    if(best>.12)throw new IllegalStateException("No stable intensity "+phase+" error="+best);
    ((net.minecraft.world.level.storage.ServerLevelData)l.m_6106_()).m_6253_(100000);l.m_8615_(6000);p.m_143403_(net.minecraft.world.level.GameType.SPECTATOR);p.m_6021_(x,160,z);log("REGION "+NAME[phase]+" x="+x+" z="+z+" target="+TARGET[phase]+" maxRainError="+best);
   }
   if(age>=20&&phase<3&&within==180){y=Math.min(l.m_151558_()-20,Math.max(100,l.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z)+6));
    cmd(l,"fill "+(x-8)+" "+y+" "+(z-8)+" "+(x+8)+" "+(y+17)+" "+(z+8)+" minecraft:air");cmd(l,"fill "+(x-8)+" "+(y-1)+" "+(z-8)+" "+(x+8)+" "+(y-1)+" "+(z+8)+" minecraft:stone");
    cmd(l,"fillbiome "+(x-32)+" "+y+" "+(z-32)+" "+(x+32)+" "+(y+3)+" "+(z+32)+" minecraft:plains");p.m_6021_(x,y+1,z);log("PLATFORM y="+y);
   }
   if(age>=20&&phase<3&&(within==300||within==420)){boolean wet=l.m_46758_(new net.minecraft.core.BlockPos(x,y+2,z));log("SERVER_RAIN style="+NAME[phase]+" wet="+wet+" age="+age);if(!wet)throw new IllegalStateException("visible rain not accepted by local game rules");}
   if(age==1520){done=true;log("END all three natural rain regions");}
  }catch(Throwable ex){result="ERROR";log("SERVER_ERROR "+ex);done=true;}
 }
 static Object field(Class<?> c,Object o,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.m_91087_();try{
  if(age>=30&&!sized){sized=true;long w=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(w,org.lwjgl.glfw.GLFW.GLFW_DECORATED,0);org.lwjgl.glfw.GLFW.glfwSetWindowSize(w,2560,1600);org.lwjgl.glfw.GLFW.glfwSetWindowPos(w,0,0);}
  if(mc.f_91074_!=null){mc.f_91074_.m_146922_(0);mc.f_91074_.m_146926_((age-20)%500>=380?12:-8);}
  if(age>=380&&!audioDropped){audioDropped=true;var c=Class.forName("com.yourname.radaraddon.weather.client.RegionalRainAudio");oldSound=field(c,null,"sound");if(oldSound==null)throw new IllegalStateException("rain source absent before recovery fixture");mc.m_91106_().m_120399_((net.minecraft.client.resources.sounds.SoundInstance)oldSound);log("AUDIO detached engine source at="+age);}
  if(age>=420&&!audioChecked){audioChecked=true;var c=Class.forName("com.yourname.radaraddon.weather.client.RegionalRainAudio");Object next=field(c,null,"sound");boolean recovered=next!=null&&next!=oldSound&&mc.m_91106_().m_120403_((net.minecraft.client.resources.sounds.SoundInstance)next);log("AUDIO recovered="+recovered+" at="+age);if(!recovered)throw new IllegalStateException("rain engine source did not recover");}
  if(Files.exists(OUT.resolve("stop.request"))){result="STOPPED";done=true;}
  if(done&&!saved){saved=true;Files.writeString(OUT.resolve("session.txt"),"result="+result+"\nphotos="+photo+"\n");mc.m_91395_();}
 }catch(Throwable ex){result="ERROR";log("CLIENT_ERROR "+ex);done=true;}}
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){if(e.phase!=TickEvent.Phase.END||done||photo>=6)return;var mc=Minecraft.m_91087_();if(mc.f_91073_==null)return;
  int wanted=20+(photo/2)*500+(photo%2==0?320:420);if(age<wanted)return;
  try{int style=photo/2;String name=NAME[style]+"-"+photo;try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve(name+".png"));}
   var c=Class.forName("com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer");Object cache=field(c,null,"CACHE");float[] a=(float[])field(cache.getClass(),cache,"data");int rain=0,snow=0;double sum=0;for(int i=0;i<256;i++){if(a[i*4+1]>.01)rain++;if(a[i*4+1]<-.01)snow++;sum+=Math.max(0,a[i*4+1]);}
   int error=org.lwjgl.opengl.GL11.glGetError();log(name+" age="+age+" rainLevel="+mc.f_91073_.m_46722_(1)+" meanColumnRain="+(sum/256)+" rainColumns="+rain+" snowColumns="+snow+" active="+c.getMethod("active").invoke(null)+" wet="+cache.getClass().getMethod("wet").invoke(cache)+" ready="+com.yourname.radaraddon.weather.client.WeatherClientState.ready()+" gl="+error);
   if(error!=0||rain<200||snow!=0)throw new IllegalStateException("rain fixture unavailable");photo++;
  }catch(Throwable ex){result="ERROR";log("FRAME_ERROR "+ex);done=true;}
 }
}
