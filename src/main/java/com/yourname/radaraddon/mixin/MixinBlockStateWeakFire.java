package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.fire.WeakFireNerf;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 弱火下调原版硬度（SRG {@code m_60800_} = getDestroySpeed）。
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class MixinBlockStateWeakFire {

	@Inject(method = "m_60800_", at = @At("RETURN"), cancellable = true, remap = false)
	private void radaraddon$weakFireHardness(BlockGetter world, BlockPos pos, CallbackInfoReturnable<Float> cir) {
		cir.setReturnValue(WeakFireNerf.scale(world, pos, cir.getReturnValueF()));
	}
}
