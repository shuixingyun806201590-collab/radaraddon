package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.cannon.giant.GiantAdapterBlock;
import com.yourname.radaraddon.cannon.giant.MountedGiantContraption;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlockEntity;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;

/**
 * ROT-2b P2: a CBC cannon mount whose block at mount + 2 is a giant rotary cannon's mount adapter assembles the whole formed
 * gun ({@link MountedGiantContraption}). Same RETURN injection as {@link MixinCannonMountRackAssembly}; only when nothing
 * else claimed the position.
 */
@Mixin(value = CannonMountBlockEntity.class, remap = false)
public class MixinCannonMountGiantAssembly {

	@Inject(
			method = "getContraption(Lnet/minecraft/core/BlockPos;)Lrbasamoyai/createbigcannons/cannon_control/contraption/AbstractMountedCannonContraption;",
			at = @At("RETURN"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$giantRotary(BlockPos pos, CallbackInfoReturnable<AbstractMountedCannonContraption> cir) {
		if (cir.getReturnValue() != null || pos == null) return;
		CannonMountBlockEntity self = (CannonMountBlockEntity) (Object) this;
		if (self.getLevel() != null && self.getLevel().getBlockState(pos).getBlock() instanceof GiantAdapterBlock)
			cir.setReturnValue(new MountedGiantContraption());
	}
}
