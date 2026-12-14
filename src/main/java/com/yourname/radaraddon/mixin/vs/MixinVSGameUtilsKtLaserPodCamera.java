package com.yourname.radaraddon.mixin.vs;

import com.yourname.radaraddon.client.DetachedWorldCamera;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

/**
 * 光电/潜望/弹头独立镜头期间，让 VS 认为本机玩家没有「船坐垫相机」。
 * 否则 {@code MixinGameRenderer.setupCameraWithMountedShip} 会覆盖 {@code Camera.setup}，
 * 视角钉在坐垫上而不是吊舱尖端。
 */
@Mixin(value = VSGameUtilsKt.class, remap = false, priority = 1200)
public class MixinVSGameUtilsKtLaserPodCamera {

	@Inject(
			method = "getShipMountedToData",
			at = @At("RETURN"),
			remap = false,
			cancellable = true,
			require = 0
	)
	private static void radaraddon$skipSeatCamForDetachedOptics(
			Entity passenger,
			Float partialTicks,
			CallbackInfoReturnable<ShipMountedToData> cir) {
		if (!(passenger instanceof LocalPlayer)) return;
		if (!passenger.level().isClientSide) return;
		if (cir.getReturnValue() == null || !DetachedWorldCamera.skipVsShipMountedCamera()) return;
        // Keep the mount transform for local rider interpolation and player model rotation.
        if (!DetachedWorldCamera.mountedCameraLookup(passenger,partialTicks)) return;
		cir.setReturnValue(null);
	}
}
