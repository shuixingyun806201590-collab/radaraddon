package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.fire.WeakFireNerf;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * 弱火下调爆炸抗性。TAOV 整船 nerf 也挂在这个方法 RETURN 上，两边都是乘算。
 */
@Mixin(ExplosionDamageCalculator.class)
public class MixinExplosionWeakFire {

	@Inject(method = "getBlockExplosionResistance", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$weakFireBlast(
			Explosion explosion,
			BlockGetter world,
			BlockPos pos,
			BlockState blockState,
			FluidState fluidState,
			CallbackInfoReturnable<Optional<Float>> cir
	) {
		Optional<Float> cur = cir.getReturnValue();
		if (cur == null || cur.isEmpty()) {
			return;
		}
		if (!com.yourname.radaraddon.munitions.WeaponFxGate.isOurExplosion(explosion)) {
			return;
		}
		float m = WeakFireNerf.multiplier(world, pos);
		if (m >= 0.999f) {
			return;
		}
		cir.setReturnValue(cur.map(f -> f * m));
	}
}
