package field92probe.sight;

import field92probe.ArmorEvidence;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A held attack and the first plate actually reached by its tip are distinct observations. */
@Mixin(targets="com.yourname.radaraddon.limb.S50ArmorCombat",remap=false)
abstract class ArmorSting {
    @Shadow @Final private long owner;
    @Shadow @Final private long victim;
    @Shadow private boolean torn;
    @Unique private boolean field92$logged;
    @Inject(method="pierce",at=@At("RETURN"))
    private void field92$pierce(CallbackInfo ci) {
        if(torn && !field92$logged) {
            field92$logged=true;
            ArmorEvidence.sting(owner,victim);
        }
    }
}
