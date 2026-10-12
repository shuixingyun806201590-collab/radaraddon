package com.yourname.radaraddon.mixin.cbc;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.lang.reflect.Method;

/**
 * 织进 CBC 后禁止硬引用 radaraddon。转台上的炮座 Contraption 用我们的控制器，避免无 BE 被拆掉。
 */
@Mixin(value = PitchOrientedContraptionEntity.class, remap = false)
public abstract class MixinPocTelNestController {

	@Unique
	private static Method radar$cbc;

	@Inject(method = "getController", at = @At("HEAD"), cancellable = true, require = 0)
	private void radaraddon$telNestCbc(CallbackInfoReturnable<ControlPitchContraption> cir) {
		try {
			if (radar$cbc == null) {
				radar$cbc = Class.forName("com.yourname.radaraddon.ordnance.OrdinanceTelNestOps", true, radar$cl())
						.getMethod("cbcController", Object.class);
			}
			Object c = radar$cbc.invoke(null, this);
			if (c instanceof ControlPitchContraption ctrl) {
				cir.setReturnValue(ctrl);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static ClassLoader radar$cl() {
		ClassLoader cl = MixinPocTelNestController.class.getClassLoader();
		return cl != null ? cl : Thread.currentThread().getContextClassLoader();
	}
}
