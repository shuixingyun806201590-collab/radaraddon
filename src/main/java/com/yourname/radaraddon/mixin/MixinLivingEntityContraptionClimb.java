package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.contraption.ContraptionClimb;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 机械动力结构（含多级转台子结构）上的梯子 / 藤蔓 / 脚手架可攀爬。顶层类。
 */
@Mixin(value = LivingEntity.class)
public abstract class MixinLivingEntityContraptionClimb {

	@Inject(method = {"onClimbable", "m_6147_"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$contraptionLadder(CallbackInfoReturnable<Boolean> cir) {
		if (!Boolean.TRUE.equals(cir.getReturnValue()) && ContraptionClimb.climbing((LivingEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
