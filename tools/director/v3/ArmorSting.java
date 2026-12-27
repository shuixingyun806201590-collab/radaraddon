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
    @Shadow private net.minecraft.world.phys.Vec3 previous;
    @Shadow private int depth;
    @Shadow private int charge;
    @Shadow private int thrust;
    @Unique private boolean field92$logged;
    @Inject(method="pierce",at=@At("RETURN"))
    private void field92$pierce(net.minecraft.server.level.ServerLevel level,Object ship,Object other,
            net.minecraft.world.phys.Vec3 at,com.yourname.radaraddon.limb.LimbTentacle arm,double power,CallbackInfo ci) {
        if(field92probe.V3.pickup && !torn)field92probe.Pickup.approach(owner,victim,at,arm.grip(),charge,thrust);
        if(torn && !field92$logged) {
            field92$logged=true;
            ArmorEvidence.sting(owner,victim);
            field92probe.Pickup.pierced(owner,victim,previous,depth);
        }
    }
}
