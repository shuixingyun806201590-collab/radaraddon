package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AIRC-4: a camera in a ship's chamber sees by the chamber's own water: over its surface no underwater fog or tint though
 * the sea is all round, under it the water's fog though the world has air there. Water blocks of the ship itself are left as
 * the game found them.
 */
@Mixin(value = Camera.class, priority = 900)
public abstract class MixinCameraAircDry {
	@Inject(method = {"getFluidInCamera()Lnet/minecraft/world/level/material/FogType;", "m_167685_()Lnet/minecraft/world/level/material/FogType;"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircCamera(CallbackInfoReturnable<FogType> cir) {
		try {
			AircDry.hookSeen(4);
			ClientLevel level = Minecraft.getInstance().level;
			Vec3 at = ((Camera) (Object) this).getPosition();
			double surface = AircDry.surfaceAtFrame(level, at.x, at.y, at.z);
			if (Double.isNaN(surface)) return;
			FogType now = cir.getReturnValue();
			if (at.y < surface) {
				if (now == FogType.NONE) cir.setReturnValue(FogType.WATER);
			} else if (now != FogType.NONE && !AircDry.shipFluidAt(level, at.x, at.y, at.z)) cir.setReturnValue(FogType.NONE);
		} catch (Throwable t) {
			AircDry.hookFailed("camera", t);
		}
	}
}
