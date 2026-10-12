package com.yourname.radaraddon.mixin.cbc;

import com.yourname.radaraddon.munitions.AiGasBlind;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

/**
 * 毒气中的 TAOV AI 船打出的 CBC 炮弹再加一层圆锥散布。
 */
@Mixin(value = AbstractCannonProjectile.class, remap = false)
public abstract class MixinAbstractCannonProjectileGas {

	/** 运行时是 SRG：Entity.tick → m_8119_。remap=false 的 “tick” 对不上。 */
	@Inject(method = "m_8119_", at = @At("HEAD"), remap = false)
	private void radar$gasScatter(CallbackInfo ci) {
		AiGasBlind.scatterPendingTick((Entity) (Object) this);
	}
}
