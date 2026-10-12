package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版潜行 / 挤方块会 {@code stopRiding}。登陆仓只允许 {@code permitDismount} 后下车。
 * 顶层类，织进原版 Entity，可以硬引用 radaraddon。
 */
@Mixin(value = Entity.class, priority = 2500)
public abstract class MixinEntityLandingPodKeep {

	@Inject(
			method = {"stopRiding", "m_8127_"},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$keepLandingPodRider(CallbackInfo ci) {
		Entity self = (Entity) (Object) this;
		Entity vehicle = self.getVehicle();
		if (!(vehicle instanceof NavalLandingPodProjectile pod)) {
			return;
		}
		if (!pod.isAlive() || !self.isAlive() || self.isRemoved()) {
			return;
		}
		if (pod.isDismountAllowed()) {
			return;
		}
		ci.cancel();
	}
}
