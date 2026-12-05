package hsebench;
import java.nio.file.*;import net.minecraft.client.Minecraft;import net.minecraft.client.Screenshot;import net.minecraftforge.api.distmarker.Dist;import net.minecraftforge.event.TickEvent;import net.minecraftforge.eventbus.api.SubscribeEvent;import net.minecraftforge.fml.common.Mod;
/** Visual-only observer. Does not change flight, camera, world or exit logic. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class DhAbVisual {
 static int lastPhase=-1,photo;static long start,startTick;static final int[] MARKS={1,20,60,120,240,400,600,800,950};
 @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e)throws Exception{
  if(e.phase!=TickEvent.Phase.END||TransitionFlight.done)return;var mc=Minecraft.m_91087_();var t=TransitionFlight.latest;if(t==null||mc.f_91073_==null||mc.f_91074_==null)return;
  String name=null;int p=t.phase();if(p!=lastPhase){lastPhase=p;name="phase-"+p;}
  if(p==9){if(start==0){start=System.nanoTime();startTick=t.worldTick();}if(photo<MARKS.length&&t.worldTick()-startTick>=MARKS[photo]){name="landing-"+MARKS[photo];photo++;}}
  if(name!=null){try(var image=Screenshot.m_92279_(mc.m_91385_())){image.m_85066_(TransitionFlight.OUT.resolve(name+".png"));}
   String row=name+",elapsedMs="+(start==0?-1:(System.nanoTime()-start)/1000000)+",worldTick="+t.worldTick()+",speed="+t.actual()+",position="+t.x()+"/"+t.y()+"/"+t.z()+",north="+t.north()+",stable="+TransitionFlight.stableOnSurface+",camera="+mc.f_91074_.m_146908_()+"/"+mc.f_91074_.m_146909_()+",gl="+org.lwjgl.opengl.GL11.glGetError()+"\n";
   Files.writeString(TransitionFlight.OUT.resolve("visual.csv"),row,StandardOpenOption.CREATE,StandardOpenOption.APPEND);
   Files.writeString(TransitionFlight.OUT.resolve("visual-dh.txt"),name+" "+com.yourname.radaraddon.dhground.client.DhGroundDhCoverage.status()+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
  }
 }
}
