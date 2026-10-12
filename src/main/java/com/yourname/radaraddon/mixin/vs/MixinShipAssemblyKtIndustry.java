package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.industry.IndustryDim;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 工业维禁止 VS 组船（会打穿 81 区块预算）。 */
@Mixin(targets = "org.valkyrienskies.mod.common.assembly.ShipAssemblyKt", remap = false)
public abstract class MixinShipAssemblyKtIndustry {

	@Inject(
			method = "createNewShipWithBlocks",
			at = @At("HEAD"),
			cancellable = true,
			require = 0
	)
	private static void radaraddon$denyIndustry(BlockPos center, @Coerce Object blocks, ServerLevel level,
			CallbackInfoReturnable<Object> cir) {
		if (IndustryDim.is(level)) {
			cir.setReturnValue(null);
		}
	}
}
