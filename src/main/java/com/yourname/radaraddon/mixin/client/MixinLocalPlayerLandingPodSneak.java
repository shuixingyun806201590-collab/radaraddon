package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 客户端 {@code LocalPlayer.rideTick} 潜行会本地 {@code stopRiding}。
 * 登陆仓下车只走服务端 {@code tryDismount}（松开 Shift 再按，或空手短按右键）。
 */
@Mixin(value = LocalPlayer.class, priority = 1200)
public abstract class MixinLocalPlayerLandingPodSneak {

	@Inject(
			method = {"wantsToStopRiding", "m_203429_", "m_6149_"},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$noSneakDismount(CallbackInfoReturnable<Boolean> cir) {
		Entity vehicle = ((LocalPlayer) (Object) this).getVehicle();
		if (vehicle instanceof NavalLandingPodProjectile) {
			cir.setReturnValue(false);
		}
	}
}
