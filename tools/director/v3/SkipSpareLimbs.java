package field92probe.sight;

import com.yourname.radaraddon.client.director.DirectorClient;
import field92probe.V3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Archived joints are drawn by DirectorFragments. Do not re-submit a culled donor's hinges. */
@Mixin(targets="com.yourname.radaraddon.limb.art.LimbPartRender",remap=false)
abstract class SkipSpareLimbs {
    @Inject(method="onStage",at=@At("HEAD"),cancellable=true)
    private static void film$spares(RenderLevelStageEvent event,CallbackInfo ci) {
        if(V3.replay && !V3.pickup && V3.hold && DirectorClient.mainExportView())ci.cancel();
    }
}
