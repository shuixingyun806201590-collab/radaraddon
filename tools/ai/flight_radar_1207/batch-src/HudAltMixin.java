package f15bench.mixin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Test jar only: synthetic Alt state, not a claim of physical keyboard/UI acceptance. */
@Mixin(targets="com.yourname.radaraddon.client.HeadTrackRenderer", remap=false)
public abstract class HudAltMixin {
    @Unique private static final boolean bench$enabled="true".equalsIgnoreCase(System.getenv("F15_HUD"));
    @Inject(method="altHeld",at=@At("HEAD"),cancellable=true,require=1,remap=false)
    private static void bench$alt(CallbackInfoReturnable<Boolean> cir) throws Exception {
        if(!bench$enabled)return;
        Object state=Class.forName("f15bench.HudInputCheck").getField("forcedAlt").get(null);
        if(state instanceof Boolean value)cir.setReturnValue(value);
    }
}
