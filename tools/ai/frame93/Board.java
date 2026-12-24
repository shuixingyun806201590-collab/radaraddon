package framebench;
import java.nio.file.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RenderLevelStageEvent;
@Mod("framebench")
@Mod.EventBusSubscriber(modid="framebench")
public class Board {
 // Test-only framebench fixture. Use a disposable world. Quits the isolated client after 31 s.
 static final Path out=Path.of(System.getProperty("frame93.out"));
 static volatile long start;
 static long prev;
 static int phase=-1;
 static boolean done;
 static void note(String s)throws Exception{Files.writeString(out.resolve("progress.txt"),System.currentTimeMillis()+" "+s+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
 static Object trace(String name)throws Exception{
 var m=Class.forName("com.yourname.radaraddon.dhground.client.DhGroundFrameTrace").getDeclaredMethod(name);
 m.setAccessible(true);return m.invoke(null);
 }
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void render(RenderLevelStageEvent e) throws Exception {
  if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL || done)return;
  long now=System.nanoTime();
  if(start==0){start=now;note("world");}
  long ms=(now-start)/1000000;
  int next=ms<6000?0:ms<11000?1:ms<19000?2:ms<26000?3:ms<31000?4:5;
  if(phase!=next){
   if(next==1)note("trace "+trace("startManual"));
   if(next==5){note("end "+trace("stopManual"));done=true;return;}
   phase=next;note("phase "+phase);
  }
  if(phase==0)return;
  long dt=phase==2?33333333L:phase==3?20000000L:9090909L;
  long wait;
  while ((wait=prev+dt-System.nanoTime())>0) java.util.concurrent.locks.LockSupport.parkNanos(wait);
  prev=System.nanoTime();
 }
 @SubscribeEvent public static void client(TickEvent.ClientTickEvent e)throws Exception {
   if(e.phase!=TickEvent.Phase.END)return;
   if(done||Files.exists(out.resolve("quit"))){var c=net.minecraft.client.Minecraft.class; Object mc=c.getMethod("m_91087_").invoke(null);c.getMethod("m_91395_").invoke(mc);}
 }
}
