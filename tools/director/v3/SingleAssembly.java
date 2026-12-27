package field92probe;

import com.jozufozu.flywheel.backend.Backend;
import com.jozufozu.flywheel.config.BackendType;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.render.ContraptionRenderDispatcher;
import com.yourname.radaraddon.client.director.DirectorClient;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The archived take supplies the moving parts. Its replacement hulls have different entity UUIDs. */
@Mod.EventBusSubscriber(modid="field92probe",value=Dist.CLIENT)
public final class SingleAssembly {
    private static boolean active;

    private SingleAssembly() {}

    public static void prepare() {
        if(!V3.replay || V3.pickup || !V3.hold)return;
        V3.report("projection only: Flywheel "+Backend.getBackendType()+" -> OFF");
        if(Backend.getBackendType()!=BackendType.OFF && !ClientCommandHandler.runCommand("flywheel backend off"))
            throw new IllegalStateException("Flywheel backend command unavailable");
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void frame(TickEvent.RenderTickEvent event) {
        if(!V3.replay || V3.pickup || !V3.hold || event.phase!=TickEvent.Phase.START)return;
        if(!DirectorClient.mainExportView()){active=false;return;}
        var level=Minecraft.getInstance().level;
        if(level==null)return;
        try {
            if(Backend.getBackendType()!=BackendType.OFF)throw new IllegalStateException("projection backend still "+Backend.getBackendType());
            // Create's independent layer is repopulated on client ticks even when entity dispatch is cancelled.
            // Clear just the frozen donor caches before beginFrame, leaving live pickup and the world untouched.
            int seen=0,parts=0,cleared=0;
            for(var e:level.entitiesForRendering()) {
                if(++seen>4096)throw new IllegalStateException("projection entity budget");
                if(!(e instanceof AbstractContraptionEntity part))continue;
                var contraption=part.getContraption();
                if(contraption==null || contraption.entity!=part)continue;
                parts++;
                if(ContraptionRenderDispatcher.invalidate(contraption))cleared++;
            }
            if(!active)V3.report("single assembly backend=OFF donorParts="+parts+" invalidated="+cleared);
            active=true;
        } catch(RuntimeException ex){V3.fail(ex);}
    }
}
