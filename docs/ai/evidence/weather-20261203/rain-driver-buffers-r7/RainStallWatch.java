package rainperf;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.client.event.RenderLevelStageEvent;
/** Probe-only bounded stack witness. Stack capture can perturb timing; never FPS acceptance. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class RainStallWatch {
 static volatile boolean active,armed;static volatile long frame,begin;static volatile String stage="idle";
 static Thread owner,worker;static final ConcurrentLinkedQueue<String> samples=new ConcurrentLinkedQueue<>();
 static volatile int attempts,discarded,expensive;static volatile long maxCapture;
 static void start(){owner=Thread.currentThread();active=true;worker=new Thread(RainStallWatch::run,"weather-stall-witness");worker.setDaemon(true);worker.setPriority(Thread.NORM_PRIORITY-1);worker.start();}
 static void stop(){active=false;LockSupport.unpark(worker);}
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void first(TickEvent.RenderTickEvent e){if(!active)return;if(e.phase==TickEvent.Phase.START){armed=false;begin=System.nanoTime();frame++;stage="RENDER_START";armed=true;}else stage="RENDER_END_LISTENERS";}
 @SubscribeEvent(priority=EventPriority.LOWEST) public static void last(TickEvent.RenderTickEvent e){if(e.phase==TickEvent.Phase.END)armed=false;}
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void stage(RenderLevelStageEvent e){if(active)stage=e.getStage().toString();}
 static void run(){long last=-1,retry=0;while(active&&attempts<128){long sequence=frame,now=System.nanoTime(),start=begin;
  if(armed&&sequence!=last&&now-start>25_000_000L&&now-start<2_000_000_000L&&now>=retry){last=sequence;attempts++;String section=stage;Thread.State state=owner.getState();StackTraceElement[] stack=owner.getStackTrace();long end=System.nanoTime(),cost=end-now;maxCapture=Math.max(maxCapture,cost);if(cost>5_000_000L){expensive++;retry=end+250_000_000L;}
   if(active&&armed&&frame==sequence){StringBuilder b=new StringBuilder("SAMPLE nano=").append(now).append(" frameStart=").append(start).append(" elapsedMs=").append((now-start)/1e6).append(" captureMs=").append(cost/1e6).append(" stage=").append(section).append(" state=").append(state).append('\n');for(int i=0;i<Math.min(48,stack.length);i++)b.append("  at ").append(stack[i]).append('\n');samples.add(b.toString());}else discarded++;
  }LockSupport.parkNanos(2_000_000L);}}
 static String report(){StringBuilder b=new StringBuilder("Observational stacks; threshold25ms; may perturb timing; a final in-flight capture may be omitted.\n");b.append("attempts=").append(attempts).append(" discarded=").append(discarded).append(" expensive=").append(expensive).append(" maxCaptureMs=").append(maxCapture/1e6).append('\n');for(String s:samples)b.append(s);return b.toString();}
}
