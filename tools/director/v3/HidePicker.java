package field92probe.sight;

import com.yourname.radaraddon.client.director.DirectorClient;
import field92probe.V3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Omit the operator's vehicle selection box in the exporting camera only. */
@Mixin(targets="com.yourname.radaraddon.client.eventveh.EventVehWorldRenderer",remap=false)
abstract class HidePicker {
    @Inject(method="onRender",at=@At("HEAD"),cancellable=true)
    private static void film$hide(RenderLevelStageEvent event,CallbackInfo ci) {
        if(V3.hold && (V3.pickup || V3.replay) && DirectorClient.mainExportView())ci.cancel();
    }
}
