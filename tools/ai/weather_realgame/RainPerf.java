package rainperf;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
import com.yourname.radaraddon.weather.*;
@Mod("hsebenchprobe")
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class RainPerf {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final int START=1200,SPAN=600,WARM=120;static final long CLOCK=100000;
 static final boolean[] NEW={false,true,true,false,false,true};
 static final double[] ms=new double[60000];static final float[] rain=new float[60000];static final boolean[] owned=new boolean[60000];static final byte[] phases=new byte[60000];static final long[] times=new long[60000];
 static volatile int age;static volatile boolean done;static int x,z,y=100,phase=-1,n;static boolean sized,saved;static long prev;static String result="PERF_FINISHED";
 static void log(String s){try{Files.writeString(OUT.resolve("rain-perf.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception ex){throw new RuntimeException(ex);}}
 static void cmd(net.minecraft.server.level.ServerLevel l,String s){log("COMMAND "+l.m_7654_().m_129892_().m_230957_(l.m_7654_().m_129893_(),s)+" "+s);}
 static void clock(net.minecraft.server.level.ServerLevel l){((net.minecraft.world.level.storage.ServerLevelData)l.m_6106_()).m_6253_(CLOCK);l.m_8615_(6000);}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){if(e.phase!=TickEvent.Phase.END||done)return;var l=e.getServer().m_129783_();if(l.m_6907_().isEmpty())return;var p=l.m_6907_().get(0);
  try{age++;
   if(age==20){WeatherSample s=new WeatherSample();double best=-1;for(int ix=-16;ix<=16;ix++)for(int iz=-16;iz<=16;iz++){double worst=1;for(int t=0;t<=SPAN;t+=20){RegionalWeatherField.sample(CLOCK+t,0,ix*1500,iz*1500,s);worst=Math.min(worst,s.rain);}if(worst>best){best=worst;x=ix*1500;z=iz*1500;}}
    if(best<.8)throw new IllegalStateException("No stable wet route: "+best);clock(l);p.m_143403_(net.minecraft.world.level.GameType.SPECTATOR);p.m_6021_(x,y,z);log("STABLE_RAIN x="+x+" z="+z+" min600Ticks="+best+" resetGameClock="+CLOCK);}
   if(age==200){y=Math.min(l.m_151558_()-20,Math.max(100,l.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z)+6));cmd(l,"fill "+(x-8)+" "+y+" "+(z-8)+" "+(x+8)+" "+(y+17)+" "+(z+8)+" minecraft:air");cmd(l,"fill "+(x-8)+" "+(y-1)+" "+(z-8)+" "+(x+8)+" "+(y-1)+" "+(z+8)+" minecraft:stone");cmd(l,"fillbiome "+(x-32)+" "+(y-8)+" "+(z-32)+" "+(x+32)+" "+(y+16)+" "+(z+32)+" minecraft:plains");p.m_6021_(x,y+1,z);}
   if(age>=START&&(age-START)%SPAN==0&&age<START+6*SPAN){clock(l);log("SERVER_PHASE "+((age-START)/SPAN)+" gameTime="+l.m_46467_());}
   if(age==START+6*SPAN){done=true;log("END ticks="+age);}
  }catch(Throwable ex){result="ERROR";log("ERROR "+ex);done=true;}
 }
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.m_91087_();try{
  if(age>=30&&!sized){sized=true;long w=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(w,org.lwjgl.glfw.GLFW.GLFW_DECORATED,0);org.lwjgl.glfw.GLFW.glfwSetWindowSize(w,2560,1600);org.lwjgl.glfw.GLFW.glfwSetWindowPos(w,0,0);}
  if(mc.f_91074_!=null){mc.f_91074_.m_146922_(0);mc.f_91074_.m_146926_(-8);}
  int s=(age-START)/SPAN;if(age>=START&&s<6&&s!=phase){phase=s;var f=WeatherConfig.class.getDeclaredField("PRECIPITATION");f.setAccessible(true);((net.minecraftforge.common.ForgeConfigSpec.BooleanValue)f.get(null)).set(NEW[s]);log("CLIENT_PHASE "+s+" new="+NEW[s]+" viewport="+mc.m_91385_().f_83915_+"x"+mc.m_91385_().f_83916_);}
  if(Files.exists(OUT.resolve("stop.request"))){result="STOPPED";done=true;}
  if(done&&!saved){saved=true;StringBuilder b=new StringBuilder("phase,newRain,nano,frameMs,rainLevel,regionalActive\n");for(int i=0;i<n;i++)b.append(phases[i]).append(',').append(NEW[phases[i]]).append(',').append(times[i]).append(',').append(ms[i]).append(',').append(rain[i]).append(',').append(owned[i]).append('\n');Files.writeString(OUT.resolve("rain-perf.csv"),b);Files.writeString(OUT.resolve("session.txt"),"result="+result+"\nframes="+n+"\n");mc.m_91395_();}
 }catch(Throwable ex){result="ERROR";log("CLIENT_ERROR "+ex);done=true;}}
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){if(e.phase!=TickEvent.Phase.END||done)return;var mc=Minecraft.m_91087_();if(mc.f_91073_==null)return;long now=System.nanoTime();int s=(age-START)/SPAN,w=(age-START)%SPAN;
  if(age>=START&&s<6&&w>=WARM&&prev!=0){if(n>=ms.length){result="ERROR";log("ERROR buffer full");done=true;}else{times[n]=now;ms[n]=(now-prev)/1e6;phases[n]=(byte)s;rain[n]=mc.f_91073_.m_46722_(1);owned[n]=com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer.active();if(n%1000==0)log("WITNESS phase="+s+" tick="+mc.f_91073_.m_46467_()+" rain="+rain[n]+" active="+owned[n]);n++;}}prev=now;
 }
}