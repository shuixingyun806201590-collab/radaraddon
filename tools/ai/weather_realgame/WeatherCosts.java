package raindiagnostic;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
/** Diagnostic only: no allocations in the measured callback, not installed in the real pack. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class WeatherCosts {
 public static long totalNs,scanNs;public static int calls,scans;public static long lifetimeCalls;
 public static void record(long ns,boolean scan){totalNs+=ns;calls++;lifetimeCalls++;if(scan){scanNs+=ns;scans++;}}
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void frame(TickEvent.RenderTickEvent e){if(e.phase==TickEvent.Phase.START){totalNs=scanNs=0;calls=scans=0;}}
}
