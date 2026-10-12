package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.fire.WeakFireNerf;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.block_armor_properties.SimpleBlockArmorProperties;

/**
 * 弱火下调 CBC 方块 toughness/hardness，仅当穿透弹是本模组（巨炮等）时。
 * Variant/仿装会调到 Simple，只挂这一处避免叠乘。 CBC 原版炮弹不改装甲表。
 */
@Mixin(value = SimpleBlockArmorProperties.class, remap = false)
public class MixinCbcArmorWeakFire {

	@Inject(method = "toughness(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Z)D", at = @At("RETURN"), cancellable = true, remap = false)
	private void radaraddon$weakFireToughness(
			Level level, BlockState state, BlockPos pos, boolean flag, CallbackInfoReturnable<Double> cir
	) {
		if (!com.yourname.radaraddon.munitions.WeaponFxGate.inOurFx()) {
			return;
		}
		cir.setReturnValue(WeakFireNerf.scaleArmor(level, pos, cir.getReturnValueD()));
	}

	@Inject(method = "hardness(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Z)D", at = @At("RETURN"), cancellable = true, remap = false)
	private void radaraddon$weakFireHardness(
			Level level, BlockState state, BlockPos pos, boolean flag, CallbackInfoReturnable<Double> cir
	) {
		if (!com.yourname.radaraddon.munitions.WeaponFxGate.inOurFx()) {
			return;
		}
		cir.setReturnValue(WeakFireNerf.scaleArmor(level, pos, cir.getReturnValueD()));
	}
}
