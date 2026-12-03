package weatherboundary;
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
public final class WeatherBoundary {
 static final Path OUT=Path.of(System.getProperty("transition.out"));
 static final int PERF_START=2200,PERF_SPAN=600,PERF_WARM=120;
 static final boolean[] PERF_NEW={false,true,true,false,false,true};
 static final float[] perfRain=new float[60000];static final boolean[] perfOwned=new boolean[60000];
 static final long[] perfNano=new long[60000];static final double[] perfMs=new double[60000];static final byte[] perfPhase=new byte[60000];
 static int perfFrames,perfSetting=-1;static long lastFrame;static boolean sized,gpuStarted;
 static volatile int age;static volatile boolean finished;static int x,z,y=160,photo;static boolean saved;static long started;
 static void log(String s){try{Files.writeString(OUT.resolve("boundary.txt"),s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}catch(Exception e){throw new RuntimeException(e);}}
 static void command(net.minecraft.server.level.ServerLevel l,String s){int r=l.m_7654_().m_129892_().m_230957_(l.m_7654_().m_129893_(),s);log("COMMAND result="+r+" "+s);}
 static void fill(net.minecraft.server.level.ServerLevel l,int radius,int low,int high,String block){command(l,"fill "+(x-radius)+" "+low+" "+(z-radius)+" "+(x+radius)+" "+high+" "+(z+radius)+" "+block);}
 static void biome(net.minecraft.server.level.ServerLevel l,String name){command(l,"fillbiome "+(x-8)+" "+(y-8)+" "+(z-8)+" "+(x+8)+" "+(y+16)+" "+(z+8)+" "+name);}
 @SubscribeEvent public static void server(TickEvent.ServerTickEvent e){
  if(e.phase!=TickEvent.Phase.END||finished)return;var l=e.getServer().m_129783_();if(l.m_6907_().isEmpty())return;var player=l.m_6907_().get(0);
  try{
   age++;if(age==1){started=System.nanoTime();log("START isolated boundary cases");}
   if(age==20){WeatherSample sample=new WeatherSample();double best=-1;for(int ix=-16;ix<=16;ix++)for(int iz=-16;iz<=16;iz++){RegionalWeatherField.sample(l.m_46467_(),0,ix*1500,iz*1500,sample);if(sample.rain*sample.storm>best){best=sample.rain*sample.storm;x=ix*1500;z=iz*1500;}}
    l.m_8615_(6000);player.m_143403_(net.minecraft.world.level.GameType.SPECTATOR);player.m_6021_(x,y,z);log("STORM x="+x+" z="+z+" score="+best);}
   if(age==180){y=Math.min(l.m_151558_()-20,Math.max(100,l.m_6924_(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z)+6));fill(l,8,y,y+17,"minecraft:air");fill(l,8,y-1,y-1,"minecraft:stone");biome(l,"minecraft:plains");player.m_6021_(x,y+1,z);log("OPEN platformY="+y);}
   if(age==400)fill(l,8,y+6,y+6,"minecraft:stone");
   if(age==600)fill(l,8,y+6,y+6,"minecraft:air");
   if(age==800){fill(l,4,y,y+4,"minecraft:water");player.m_6021_(x,y+.5,z);}
   if(age==1000){fill(l,4,y,y+4,"minecraft:air");player.m_6021_(x,y+1,z);}
   if(age==1100)biome(l,"minecraft:snowy_plains");
   if(age==1500)biome(l,"minecraft:plains");
   if(age==300||age==500||age==700||age==900||age==1200||age==1650){var at=new net.minecraft.core.BlockPos(x,y+2,z);log("SERVER case="+age+" rainingAt="+l.m_46758_(at)+" regional="+RegionalWeatherAccess.enabled(l));}
   if(age==2100)player.m_6021_(x,3500,z);
   if(age==2160)player.m_6021_(x,y+1,z);
   if(age==1700||age==1900){var f=WeatherConfig.class.getDeclaredField("SERVER");f.setAccessible(true);((net.minecraftforge.common.ForgeConfigSpec.BooleanValue)f.get(null)).set(age==1900);log("SERVER regional="+(age==1900));}
   if(age==PERF_START+PERF_SPAN*6){finished=true;log("END ticks="+age+" seconds="+(System.nanoTime()-started)/1e9);}
  }catch(Throwable ex){ex.printStackTrace();log("ERROR "+ex);finished=true;}
 }
 static Object field(Class<?> c,Object o,String name)throws Exception{var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);}
 static void set(Class<?> c,String name,Object value)throws Exception{var f=c.getDeclaredField(name);f.setAccessible(true);f.set(null,value);}
 static void switchRain(boolean v)throws Exception{var f=WeatherConfig.class.getDeclaredField("PRECIPITATION");f.setAccessible(true);((net.minecraftforge.common.ForgeConfigSpec.BooleanValue)f.get(null)).set(v);log("CLIENT precipitation="+v);}
 static boolean disabled,reloaded,reenabled,thunderQueued,clearedFixture;
 static void timing(boolean enabled)throws Exception{var c=Class.forName("com.yourname.radaraddon.dhground.client.DhGroundComposite");var f=c.getDeclaredField("gpuTiming");f.setAccessible(true);f.setBoolean(null,enabled);log("CLIENT GPU diagnostic="+enabled);}
 static void savePerf()throws Exception{StringBuilder s=new StringBuilder("phase,newRain,nano,frameMs,rainLevel,regionalActive\n");for(int i=0;i<perfFrames;i++)s.append(perfPhase[i]).append(',').append(PERF_NEW[perfPhase[i]]).append(',').append(perfNano[i]).append(',').append(perfMs[i]).append(',').append(perfRain[i]).append(',').append(perfOwned[i]).append('\n');Files.writeString(OUT.resolve("rain-perf.csv"),s);log("PERF frames="+perfFrames);}

 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e){
  if(e.phase!=TickEvent.Phase.END)return;var mc=Minecraft.m_91087_();
  try{if(age>=30&&!sized){sized=true;long w=org.lwjgl.glfw.GLFW.glfwGetCurrentContext();org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(w,org.lwjgl.glfw.GLFW.GLFW_DECORATED,0);org.lwjgl.glfw.GLFW.glfwSetWindowSize(w,2560,1600);org.lwjgl.glfw.GLFW.glfwSetWindowPos(w,0,0);}
   if(age>=40&&!gpuStarted){gpuStarted=true;timing(true);}
   int stage=(age-PERF_START)/PERF_SPAN;if(age>=PERF_START&&stage<6&&stage!=perfSetting){perfSetting=stage;timing(false);switchRain(PERF_NEW[stage]);log("PERF_STAGE "+stage+" newRain="+PERF_NEW[stage]+" warmTicks="+PERF_WARM+" target2560x1600");}
   if(mc.f_91074_!=null){mc.f_91074_.m_146922_(0);mc.f_91074_.m_146926_(age>=2100&&age<2160?0:-8);}
   if(age>=1300&&!disabled){disabled=true;switchRain(false);}if(age>=1400&&!reloaded){reloaded=true;com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer.reload();log("CLIENT cloud reload");}
   if(age>=1500&&!reenabled){reenabled=true;switchRain(true);}
   if(age>=1600&&!thunderQueued&&mc.f_91073_!=null){thunderQueued=true;var flash=new StormFlash();flash.born=mc.f_91073_.m_46467_();flash.cellX=12345;flash.cellZ=-12345;com.yourname.radaraddon.weather.client.StormThunderAudio.offer(flash,10000,flash.born);log("CLIENT queued controlled distant thunder before server disable");}
   if(age>=2160&&!clearedFixture){clearedFixture=true;var ac=Class.forName("com.yourname.radaraddon.weather.client.StormThunderAudio");java.util.Arrays.fill((boolean[])field(ac,null,"queued"),false);log("CLIENT clear controlled-bolt thunder before measured rain phases");}
   if(Files.exists(OUT.resolve("stop.request")))finished=true;
   if(finished&&!saved){saved=true;savePerf();Files.writeString(OUT.resolve("session.txt"),"result=BOUNDARY_FINISHED\n");mc.m_91395_();}
  }catch(Throwable ex){log("CLIENT_ERROR "+ex);finished=true;}
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
  if(e.phase==TickEvent.Phase.START&&age>=2100&&age<2160){try{var mc=Minecraft.m_91087_();if(mc.f_91073_!=null){
   var c=Class.forName("com.yourname.radaraddon.dhground.client.cloud.StormWeatherVisual");var events=(StormFlash[])field(c,null,"EVENTS");var f=events[0];f.x=x;f.y=3500;f.z=z+5000;f.span=600;f.seed=12345;f.born=mc.f_91073_.m_46467_()-2;f.distanceSquared=25000000;f.cellX=12345;f.cellZ=-12345;
   set(c,"world",mc.f_91073_);set(c,"lastTick",mc.f_91073_.m_46467_());set(c,"cellX",(int)Math.floor(x/6000.));set(c,"cellZ",(int)Math.floor(z/6000.));set(c,"count",1);
  }}catch(Throwable ex){log("FIXTURE_ERROR "+ex);finished=true;}return;}
  if(e.phase!=TickEvent.Phase.END||age<1)return;var mc=Minecraft.m_91087_();if(mc.f_91073_==null||mc.f_91074_==null)return;
  long now=System.nanoTime();int phase=(age-PERF_START)/PERF_SPAN,within=(age-PERF_START)%PERF_SPAN;
  if(age>=PERF_START&&phase<6&&within>=PERF_WARM&&lastFrame!=0){if(perfFrames>=perfMs.length){log("ERROR perf buffer full");finished=true;}else{perfNano[perfFrames]=now;perfMs[perfFrames]=(now-lastFrame)/1e6;perfPhase[perfFrames]=(byte)phase;perfRain[perfFrames]=mc.f_91073_.m_46722_(1);perfOwned[perfFrames]=com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer.active();perfFrames++;}}
  lastFrame=now;
  int[] marks={300,500,700,900,1200,1350,1450,1650,1850,2050,2140};if(photo>=marks.length||age<marks[photo])return;int wanted=marks[photo++];
  try{String name="boundary-"+wanted+"-"+age;try(var im=Screenshot.m_92279_(mc.m_91385_())){im.m_85066_(OUT.resolve(name+".png"));}
   var c=Class.forName("com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer");Object cache=field(c,null,"CACHE");float[] data=(float[])field(cache.getClass(),cache,"data");int snow=0,rain=0;for(int i=0;i<256;i++){if(data[i*4+1]<-.01)snow++;if(data[i*4+1]>.01)rain++;}
   var audio=Class.forName("com.yourname.radaraddon.weather.client.StormThunderAudio");int pending=0;for(boolean q:(boolean[])field(audio,null,"queued"))if(q)pending++;
   var composite=Class.forName("com.yourname.radaraddon.dhground.client.DhGroundComposite");log(name+" gpuSum="+java.util.Arrays.toString((double[])field(composite,null,"GPU_SUM"))+" gpuN="+java.util.Arrays.toString((long[])field(composite,null,"GPU_N")));
   var cloud=Class.forName("com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer");var projection=new org.joml.Matrix4f((org.joml.Matrix4f)field(cloud,null,"INVERSE_PROJECTION")).invert();log(name+" projectionFar="+(projection.m32()/(projection.m22()+1)));
   log(name+" viewport="+mc.m_91385_().f_83915_+"x"+mc.m_91385_().f_83916_);
   log(name+" thunderPending="+pending+" regional="+RegionalWeatherAccess.enabled(mc.f_91073_));
   log(name+" active="+c.getMethod("active").invoke(null)+" gain="+c.getMethod("soundGain").invoke(null)+" wet="+cache.getClass().getMethod("wet").invoke(cache)+" rainColumns="+rain+" snowColumns="+snow+" ready="+com.yourname.radaraddon.weather.client.WeatherClientState.ready()+" gl="+org.lwjgl.opengl.GL11.glGetError());
  }catch(Throwable ex){log("FRAME_ERROR "+ex);finished=true;}
 }
}
