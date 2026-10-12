package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.client.NavalLandingPodCabinClient;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 第一人称坐在登陆仓里仍画玩家身体（头在 CabinClient 里藏）。顶层类，禁止内部类型。
 */
@Mixin(value = Camera.class, priority = 1100)
public abstract class MixinCameraLandingPodBody {

	@Inject(
			method = {
					"isDetached()Z",
					"m_90593_()Z"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$podShowBody(CallbackInfoReturnable<Boolean> cir) {
		try {
			if (NavalLandingPodCabinClient.showOwnBody()) {
				cir.setReturnValue(true);
			}
		} catch (Throwable ignored) {
		}
	}
}
