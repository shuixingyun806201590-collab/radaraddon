package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** AIRC-4a: a camera in a ship's dry cabin is in no fluid: no underwater fog, no underwater tint, though the sea is all round. */
@Mixin(value = Camera.class, priority = 900)
public abstract class MixinCameraAircDry {
	@Inject(method = {"getFluidInCamera()Lnet/minecraft/world/level/material/FogType;", "m_167685_()Lnet/minecraft/world/level/material/FogType;"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircDryCamera(CallbackInfoReturnable<FogType> cir) {
		try {
			if (cir.getReturnValue() == FogType.NONE) return;
			Vec3 at = ((Camera) (Object) this).getPosition();
			if (AircDry.at(Minecraft.getInstance().level, at.x, at.y, at.z)) cir.setReturnValue(FogType.NONE);
		} catch (Throwable ignored) {
		}
	}
}
