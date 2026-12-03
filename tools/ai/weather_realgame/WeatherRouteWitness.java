package hsebench;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.api.distmarker.Dist;
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class WeatherRouteWitness {
 static java.lang.reflect.Method active,gain; static boolean initialized,saved;static int ticks;
 static final StringBuilder rows=new StringBuilder("phase,worldTick,regionalPrecipitation,soundGain\n");
 @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(TickEvent.ClientTickEvent e)throws Exception{
  if(e.phase!=TickEvent.Phase.END||!TransitionFlight.active||TransitionFlight.latest==null)return;
  if(!initialized){initialized=true;try{var c=Class.forName("com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer");active=c.getMethod("active");gain=c.getMethod("soundGain");}catch(ClassNotFoundException baseline){}}
  if(++ticks%20==0){var t=TransitionFlight.latest;rows.append(t.phase()).append(',').append(t.worldTick()).append(',').append(active==null?false:active.invoke(null)).append(',').append(gain==null?0:gain.invoke(null)).append('\n');}
  if(TransitionFlight.done&&!saved){saved=true;java.nio.file.Files.writeString(TransitionFlight.OUT.resolve("weather-route.csv"),rows);}
 }
}