package hsebench;
import java.nio.file.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
/** CPU-only timing: no GL query, sampler, allocation, or disk I/O within a measured call. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class CloudCpuCost {
 private static final int CAP=200000;
 private static final long[] starts=new long[15],rows=new long[CAP*5];
 private static int used,dropped; private static boolean saved;
 public static void start(int kind){starts[kind]=System.nanoTime();}
 public static void end(int kind){
  long end=System.nanoTime();
  if(used==CAP){dropped++;return;}
  int at=used++*5;rows[at]=starts[kind];rows[at+1]=end-starts[kind];rows[at+2]=kind;
  rows[at+3]=TransitionFlight.publishedState;rows[at+4]=TransitionFlight.publishedWorld;
 }
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
  if(e.phase!=TickEvent.Phase.END||!TransitionFlight.done||saved)return;
  saved=true;
  try(var out=Files.newBufferedWriter(Path.of(System.getProperty("transition.out"),"cloud-cpu-cost.csv"))){
   out.write("startNano,cpuNs,kind,state,worldTick\n");
   for(int n=0;n<used;n++){int at=n*5;for(int i=0;i<5;i++){if(i>0)out.write(',');out.write(Long.toString(rows[at+i]));}out.write('\n');}
   Files.writeString(Path.of(System.getProperty("transition.out"),"cloud-cpu-cost-status.txt"),"samples="+used+" dropped="+dropped+" kinds=0:save,1:restore,2:depthCopy,3:captureHandler,4:drawHandler,5:embUpdateChunks,6:embUploadChunks,7:embProcessBuildResults,8:farMeshUpload,9:clientTick,10:mainTasks,11:present,12:chunkPacket,13:gameRender,14:fpsLimit\n");
  }catch(Exception ex){throw new RuntimeException(ex);}
 }
}
