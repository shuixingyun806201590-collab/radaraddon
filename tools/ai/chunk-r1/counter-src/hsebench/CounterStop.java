package hsebench;
import java.nio.file.Files;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;
/** Functional cases need one low/high cycle, not a repeat of the complete performance route. */
@Mod.EventBusSubscriber(modid="hsebenchprobe",value=Dist.CLIENT)
public final class CounterStop {
    @SubscribeEvent(priority=EventPriority.LOWEST) public static void tick(TickEvent.ServerTickEvent e)throws Exception{
        if(!Boolean.getBoolean("chunk.groundCase")||e.phase!=TickEvent.Phase.END||TransitionFlight.done||TransitionFlight.latest==null||TransitionFlight.latest.phase()<5)return;
        Files.writeString(TransitionFlight.OUT.resolve("counter-window.txt"),"Functional scene only: approach, down1, low1, up1, high1. END means scene completed, not acceptance passed. Check enemy/ground evidence separately.\n");
        TransitionFlight.finish("END");
    }
}
