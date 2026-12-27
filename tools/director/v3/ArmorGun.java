package field92probe.sight;

import field92probe.ArmorEvidence;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets="com.yourname.radaraddon.bread.block.BreadHmgFire",remap=false)
abstract class ArmorGun {
    @Inject(method="fireS50Hull",at=@At("HEAD"))
    private static void field92$gun(ServerLevel level,BlockPos pos,BlockState state,BlockEntity be,long ship,
                                    CallbackInfoReturnable<Boolean> ci) {
        ArmorEvidence.aim(level,ship);
    }
    @Inject(method="fireS50Hull",at=@At("RETURN"))
    private static void field92$gunEnd(ServerLevel level,BlockPos pos,BlockState state,BlockEntity be,long ship,
                                       CallbackInfoReturnable<Boolean> ci) {
        ArmorEvidence.aim(level,0);
    }
}
