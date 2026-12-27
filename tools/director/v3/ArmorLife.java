package field92probe.sight;

import field92probe.ArmorEvidence;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mirror the existing server notification without taking anything from the director's queue. */
@Mixin(targets="com.yourname.radaraddon.director.NativeBreaks",remap=false)
abstract class ArmorLife {
    @Inject(method="note",at=@At("RETURN"))
    private static void field92$life(ServerLevel level,String kind,long ship,double x,double y,double z,
                                     String detail,UUID entity,CallbackInfo ci) {
        ArmorEvidence.life(level,kind,ship,x,y,z,detail,entity);
    }
}
