package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.compat.taov.FlammableCriticalMine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 易燃要害硬度从 900 改成石头（1.5）。SRG {@code m_60800_} = getDestroySpeed。
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class MixinFlammableCriticalMine {

	@Inject(method = "m_60800_", at = @At("HEAD"), cancellable = true, remap = false)
	private void radaraddon$flammableMine(BlockGetter world, BlockPos pos, CallbackInfoReturnable<Float> cir) {
		if (((Object) this) instanceof BlockState state && FlammableCriticalMine.matches(state)) {
			cir.setReturnValue(FlammableCriticalMine.DESTROY_SPEED);
		}
	}
}
