package field92probe.sight;

import field92probe.ArmorEvidence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observe the two existing boundaries around CBC's real calculateBlockPenetration. */
@Mixin(targets="com.yourname.radaraddon.sfx.hit.HitSfxBridge",remap=false)
abstract class ArmorObserver {
    @Inject(method="begin",at=@At("HEAD"))
    private static void field92$before(Object projectile,CallbackInfo ci) {
        ArmorEvidence.begin(projectile);
    }
    @Inject(method="cbcBlock",at=@At("HEAD"))
    private static void field92$after(Object projectile,Object state,Object hit,String outcome,Object before,CallbackInfo ci) {
        ArmorEvidence.contact(projectile,state,hit,outcome,before);
    }
}
